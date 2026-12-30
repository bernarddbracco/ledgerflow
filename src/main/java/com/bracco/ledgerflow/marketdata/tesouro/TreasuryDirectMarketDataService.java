package com.bracco.ledgerflow.marketdata.tesouro;

import com.bracco.ledgerflow.instrument.AssetClass;
import com.bracco.ledgerflow.instrument.InstrumentAlreadyExistsException;
import com.bracco.ledgerflow.instrument.InstrumentPriceAlreadyExistsException;
import com.bracco.ledgerflow.instrument.InstrumentPriceService;
import com.bracco.ledgerflow.instrument.InstrumentService;
import com.bracco.ledgerflow.instrument.InvestmentInstrument;
import com.bracco.ledgerflow.instrument.InvestmentInstrumentRepository;
import com.bracco.ledgerflow.instrument.PriceOrigin;
import com.bracco.ledgerflow.instrument.PriceType;
import java.net.URI;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import com.github.f4b6a3.uuid.UuidCreator;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.JsonNode;

@Service
public class TreasuryDirectMarketDataService {

    private static final Logger log = LoggerFactory.getLogger(TreasuryDirectMarketDataService.class);
    private static final String SOURCE = "TESOURO_DIRETO";
    private static final String DEFAULT_METADATA_URL =
            "https://www.tesourotransparente.gov.br/ckan/api/3/action/package_show"
                    + "?id=taxas-dos-titulos-ofertados-pelo-tesouro-direto";
    private static final DateTimeFormatter CODE_DATE = DateTimeFormatter.BASIC_ISO_DATE;

    private final RestClient restClient;
    private final TreasuryDirectCsvParser csvParser;
    private final InstrumentService instrumentService;
    private final InvestmentInstrumentRepository instrumentRepository;
    private final InstrumentPriceService priceService;
    private final JdbcTemplate jdbc;
    private final String metadataUrl;

    public TreasuryDirectMarketDataService(
            TreasuryDirectCsvParser csvParser,
            InstrumentService instrumentService,
            InvestmentInstrumentRepository instrumentRepository,
            InstrumentPriceService priceService,
            JdbcTemplate jdbc,
            @Value("${app.market-data.treasury-direct.metadata-url:" + DEFAULT_METADATA_URL + "}") String metadataUrl) {
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(Duration.ofSeconds(10));
        requestFactory.setReadTimeout(Duration.ofSeconds(90));
        this.restClient = RestClient.builder().requestFactory(requestFactory).build();
        this.csvParser = csvParser;
        this.instrumentService = instrumentService;
        this.instrumentRepository = instrumentRepository;
        this.priceService = priceService;
        this.jdbc = jdbc;
        this.metadataUrl = metadataUrl;
    }

    public TreasuryDirectSyncResult syncLatest() {
        JsonNode metadata = restClient.get().uri(metadataUrl).retrieve().body(JsonNode.class);
        if (metadata == null || !metadata.path("success").asBoolean()) {
            throw new IllegalStateException("Tesouro Transparente did not return valid dataset metadata");
        }

        String csvUrl = findCsvUrl(metadata.path("result").path("resources"));
        byte[] csvBytes = restClient.get().uri(csvUrl).retrieve().body(byte[].class);
        if (csvBytes == null || csvBytes.length == 0) {
            throw new IllegalStateException("Tesouro Transparente CSV resource is empty");
        }
        String csv = new String(csvBytes, StandardCharsets.UTF_8);
        List<TreasuryDirectQuote> quotes = csvParser.parseLatestQuotes(csv);
        Instant observedAt = Instant.now();

        int imported = 0;
        int duplicates = 0;
        int skipped = 0;
        for (TreasuryDirectQuote quote : quotes) {
            InvestmentInstrument instrument;
            try {
                instrument = resolveInstrument(quote);
            } catch (IllegalArgumentException exception) {
                skipped++;
                log.warn("Skipping unsupported Tesouro Direto title '{}': {}", quote.title(), exception.getMessage());
                continue;
            }
            persistQuoteSnapshot(instrument, quote, observedAt);
            if (quote.markToMarketPrice() == null || quote.markToMarketPrice().signum() <= 0) {
                skipped++;
                continue;
            }
            try {
                String reference = instrument.getCode() + ":" + quote.referenceDate();
                priceService.importProviderPrice(
                        instrument.getId(),
                        quote.markToMarketPrice(),
                        "BRL",
                        SOURCE,
                        reference,
                        PriceOrigin.OFFICIAL_PROVIDER,
                        PriceType.MARK_TO_MARKET,
                        "Tesouro Transparente PU Base Manha (D0)",
                        quote.referenceDate().atStartOfDay().toInstant(ZoneOffset.UTC),
                        observedAt);
                imported++;
            } catch (InstrumentPriceAlreadyExistsException exception) {
                duplicates++;
            }
        }

        TreasuryDirectSyncResult result = new TreasuryDirectSyncResult(
                quotes.getFirst().referenceDate(), quotes.size(), imported, duplicates, skipped);
        log.info("Tesouro Direto sync completed: referenceDate={}, rows={}, imported={}, duplicates={}, skipped={}",
                result.referenceDate(), result.rowsFound(), result.imported(), result.duplicates(), result.skipped());
        return result;
    }

    private void persistQuoteSnapshot(InvestmentInstrument instrument, TreasuryDirectQuote quote, Instant importedAt) {
        jdbc.update("""
                INSERT INTO public.treasury_direct_quotes
                    (id, instrument_id, official_title, reference_date, purchase_rate, redemption_rate,
                     purchase_price, redemption_price, mark_to_market_price, source, imported_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, 'TESOURO_TRANSPARENTE', ?)
                ON CONFLICT (instrument_id, reference_date) DO UPDATE SET
                    official_title = EXCLUDED.official_title,
                    purchase_rate = EXCLUDED.purchase_rate,
                    redemption_rate = EXCLUDED.redemption_rate,
                    purchase_price = EXCLUDED.purchase_price,
                    redemption_price = EXCLUDED.redemption_price,
                    mark_to_market_price = EXCLUDED.mark_to_market_price,
                    imported_at = EXCLUDED.imported_at
                """,
                UuidCreator.getTimeOrderedEpoch(), instrument.getId(), quote.title(), quote.referenceDate(),
                quote.purchaseRate(), quote.redemptionRate(), quote.purchasePrice(), quote.redemptionPrice(),
                quote.markToMarketPrice(), importedAt);
    }

    public TreasuryDirectQuoteSnapshotResponse latestQuote(String code, java.time.LocalDate maturityDate) {
        return jdbc.query("""
                SELECT q.official_title, q.reference_date, q.purchase_rate, q.redemption_rate,
                       q.purchase_price, q.redemption_price, q.mark_to_market_price, q.source, q.imported_at
                FROM public.treasury_direct_quotes q
                JOIN public.bonds b ON b.instrument_id = q.instrument_id
                WHERE b.code = ? AND b.maturity_date = ?
                ORDER BY q.reference_date DESC
                LIMIT 1
                """, (rs, row) -> new TreasuryDirectQuoteSnapshotResponse(
                rs.getString("official_title"),
                rs.getObject("reference_date", java.time.LocalDate.class),
                rs.getBigDecimal("purchase_rate"),
                rs.getBigDecimal("redemption_rate"),
                rs.getBigDecimal("purchase_price"),
                rs.getBigDecimal("redemption_price"),
                rs.getBigDecimal("mark_to_market_price"),
                rs.getString("source"),
                rs.getTimestamp("imported_at").toInstant()), code, maturityDate)
                .stream().findFirst().orElse(null);
    }

    private String findCsvUrl(JsonNode resources) {
        if (resources == null || !resources.isArray()) {
            throw new IllegalStateException("Tesouro Transparente dataset has no resource list");
        }
        for (JsonNode resource : resources) {
            String format = resource.path("format").asString("");
            String name = resource.path("name").asString("");
            String url = resource.path("url").asString("");
            if ("CSV".equalsIgnoreCase(format) && name.toLowerCase(Locale.ROOT).contains("taxas")
                    && !url.isBlank()) {
                URI uri = URI.create(url);
                if (!"https".equalsIgnoreCase(uri.getScheme())
                        || !("www.tesourotransparente.gov.br".equalsIgnoreCase(uri.getHost())
                        || "tesourotransparente.gov.br".equalsIgnoreCase(uri.getHost()))) {
                    throw new IllegalStateException("Unexpected host in Tesouro Transparente CSV resource URL");
                }
                return url;
            }
        }
        throw new IllegalStateException("Tesouro Transparente dataset does not expose the expected CSV resource");
    }

    private InvestmentInstrument resolveInstrument(TreasuryDirectQuote quote) {
        String family = titleFamily(quote.title());
        String code = intuitiveCode(family);
        String normalizedCode = code.toLowerCase(Locale.ROOT);
        InvestmentInstrument instrument = instrumentRepository
                .findByNormalizedCodeAndMaturityDate(normalizedCode, quote.maturityDate())
                .orElseGet(() -> {
                    String legacyCode = ("TD-" + family + "-" + quote.maturityDate().format(CODE_DATE))
                            .toLowerCase(Locale.ROOT);
                    return instrumentRepository.findByNormalizedCodeAndMaturityDate(legacyCode, quote.maturityDate())
                            .orElseGet(() -> {
                                try {
                                    return instrumentService.create(
                                            code, quote.title(), AssetClass.FIXED_INCOME, "BRL", null,
                                            "Tesouro Direto", "TESOURO DIRETO", quote.maturityDate());
                                } catch (InstrumentAlreadyExistsException exception) {
                                    return instrumentRepository.findByNormalizedCodeAndMaturityDate(
                                            normalizedCode, quote.maturityDate()).orElseThrow(() -> exception);
                                }
                            });
                });

        instrumentService.registerOfficialIdentifier(
                instrument.getId(), com.bracco.ledgerflow.instrument.InstrumentIdentifier.Kind.MARKET_DATA,
                "TESOURO_DIRETO:" + family + ":" + quote.maturityDate().format(CODE_DATE));

        var issuerId = jdbc.queryForObject(
                "SELECT id FROM public.issuers WHERE code = 'TESOURO_DIRETO'",
                java.util.UUID.class);
        jdbc.update("""
                UPDATE public.investment_instruments
                SET issuer_id = ?, issuer = 'Tesouro Direto'
                WHERE id = ?
                """, issuerId, instrument.getId());
        jdbc.update("""
                INSERT INTO public.bonds
                    (code, maturity_date, instrument_id, indexer, coupon_payments_per_year, amortization_type)
                VALUES (?, ?, ?, ?, ?, ?)
                ON CONFLICT (code, maturity_date) DO UPDATE SET
                    indexer = COALESCE(public.bonds.indexer, EXCLUDED.indexer),
                    coupon_payments_per_year = COALESCE(public.bonds.coupon_payments_per_year, EXCLUDED.coupon_payments_per_year),
                    amortization_type = COALESCE(public.bonds.amortization_type, EXCLUDED.amortization_type)
                """, instrument.getCode(), quote.maturityDate(), instrument.getId(),
                indexerForFamily(family), couponFrequencyForFamily(family), amortizationForFamily(family));
        return instrument;
    }

    private String indexerForFamily(String family) {
        return switch (family) {
            case "SELIC" -> "SELIC";
            case "IPCA", "IPCA-JS", "RENDA", "EDUCA" -> "IPCA";
            case "IGPM-JS" -> "IGP-M";
            case "PREFIXADO", "PREFIXADO-JS" -> "PREFIXED";
            default -> null;
        };
    }

    private Integer couponFrequencyForFamily(String family) {
        return switch (family) {
            case "IPCA-JS", "IGPM-JS", "PREFIXADO-JS" -> 2;
            case "SELIC", "IPCA", "PREFIXADO" -> 0;
            default -> null;
        };
    }

    private String amortizationForFamily(String family) {
        return switch (family) {
            case "SELIC", "IPCA", "PREFIXADO" -> "BULLET";
            case "IPCA-JS", "IGPM-JS", "PREFIXADO-JS" -> "PERIODIC_INTEREST";
            default -> null;
        };
    }

    private String intuitiveCode(String family) {
        return switch (family) {
            case "SELIC" -> "LFT";
            case "IGPM-JS" -> "NTN-C";
            case "EDUCA" -> "Educa+";
            case "RENDA" -> "RendA+";
            case "IPCA" -> "NTN-B-PRINCIPAL";
            case "IPCA-JS" -> "NTN-B";
            case "PREFIXADO" -> "LTN";
            case "PREFIXADO-JS" -> "NTN-F";
            default -> throw new IllegalArgumentException("Unsupported Tesouro Direto family: " + family);
        };
    }

    private String titleFamily(String title) {
        String normalized = title.toUpperCase(Locale.ROOT);
        if (normalized.contains("SELIC") || normalized.contains("LFT")) return "SELIC";
        if (normalized.contains("IGP") || normalized.contains("NTN-C")) return "IGPM-JS";
        if (normalized.contains("EDUCA")) return "EDUCA";
        if (normalized.contains("RENDA")) return "RENDA";
        if (normalized.contains("NTN-B") && normalized.contains("PRINC")) return "IPCA";
        if (normalized.contains("IPCA") && normalized.contains("JUROS")) return "IPCA-JS";
        if (normalized.contains("NTN-B")) return "IPCA-JS";
        if (normalized.contains("IPCA")) return "IPCA";
        if (normalized.contains("PREFIXADO") && normalized.contains("JUROS") || normalized.contains("NTN-F")) return "PREFIXADO-JS";
        if (normalized.contains("PREFIXADO") || normalized.contains("LTN")) return "PREFIXADO";
        throw new IllegalArgumentException("Unsupported Tesouro Direto title: " + title);
    }
}
