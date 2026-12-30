package com.bracco.ledgerflow.marketdata.provider.tesouro;

import com.bracco.ledgerflow.marketdata.domain.MarketDataCatalogService;
import com.bracco.ledgerflow.marketdata.domain.MarketDataImportRunService;
import com.bracco.ledgerflow.marketdata.domain.MarketPriceImportService;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.JsonNode;

@Service
public class TreasuryDirectMarketDataAdapter {

    private static final Logger log = LoggerFactory.getLogger(TreasuryDirectMarketDataAdapter.class);
    private static final String PROVIDER = "TESOURO_DIRETO";
    private static final String DEFAULT_METADATA_URL =
            "https://www.tesourotransparente.gov.br/ckan/api/3/action/package_show"
                    + "?id=taxas-dos-titulos-ofertados-pelo-tesouro-direto";
    private static final DateTimeFormatter CODE_DATE = DateTimeFormatter.BASIC_ISO_DATE;

    private final RestClient client;
    private final TreasuryDirectCsvParser parser;
    private final MarketDataCatalogService catalog;
    private final MarketPriceImportService prices;
    private final MarketDataImportRunService importRuns;
    private final String metadataUrl;

    public TreasuryDirectMarketDataAdapter(
            TreasuryDirectCsvParser parser,
            MarketDataCatalogService catalog,
            MarketPriceImportService prices,
            MarketDataImportRunService importRuns,
            @Value("${app.market-data.treasury-direct.metadata-url:" + DEFAULT_METADATA_URL + "}") String metadataUrl) {
        var factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(15));
        factory.setReadTimeout(Duration.ofSeconds(90));
        this.client = RestClient.builder().requestFactory(factory).build();
        this.parser = parser;
        this.catalog = catalog;
        this.prices = prices;
        this.importRuns = importRuns;
        this.metadataUrl = metadataUrl;
    }

    public TreasuryDirectImportResult importLatest(String requestedBy) {
        UUID runId = importRuns.start(PROVIDER, "DAILY_MARK_TO_MARKET",
                Map.of("dataset", "taxas-dos-titulos-ofertados-pelo-tesouro-direto"), requestedBy);
        try {
            JsonNode metadata = client.get().uri(metadataUrl).retrieve().body(JsonNode.class);
            if (metadata == null || !metadata.path("success").asBoolean()) {
                throw new IllegalStateException("Tesouro Transparente did not return valid dataset metadata");
            }

            String csvUrl = findCsvUrl(metadata.path("result").path("resources"));
            byte[] csvBytes = client.get().uri(csvUrl).retrieve().body(byte[].class);
            if (csvBytes == null || csvBytes.length == 0) {
                throw new IllegalStateException("Tesouro Transparente CSV resource is empty");
            }

            List<TreasuryDirectQuote> quotes = parser.parseLatestQuotes(new String(csvBytes, StandardCharsets.UTF_8));
            Instant observedAt = Instant.now();
            long inserted = 0;
            long updated = 0;
            long skipped = 0;
            long failed = 0;

            for (int quoteIndex = 0; quoteIndex < quotes.size(); quoteIndex++) {
                TreasuryDirectQuote quote = quotes.get(quoteIndex);
                if ((quoteIndex + 1) % 50 == 0) {
                    importRuns.progress(runId, quoteIndex + 1L, inserted, updated, skipped, failed);
                }
                final String family;
                try {
                    family = titleFamily(quote.title());
                } catch (IllegalArgumentException exception) {
                    skipped++;
                    log.warn("Skipping unsupported Tesouro Direto title '{}': {}", quote.title(), exception.getMessage());
                    continue;
                }

                try {
                    String maturityCode = quote.maturityDate().format(CODE_DATE);
                    String canonicalKey = "BR:TESOURO_DIRETO:" + family + ":" + maturityCode;
                    String externalIdentifier = family + ":" + maturityCode;
                    var instrument = catalog.resolveInstrument(
                            canonicalKey,
                            "FIXED_INCOME",
                            quote.title(),
                            "BRL",
                            null,
                            PROVIDER,
                            "TITLE_MATURITY",
                            externalIdentifier,
                            null,
                            null);

                    if (quote.markToMarketPrice() == null || quote.markToMarketPrice().signum() <= 0) {
                        skipped++;
                        continue;
                    }

                    String sourceRecordKey = externalIdentifier + "|" + quote.referenceDate() + "|PU_BASE_MANHA";
                    var outcome = prices.importPrice(
                            instrument.getId(),
                            PROVIDER,
                            sourceRecordKey,
                            quote.title() + "|" + quote.referenceDate(),
                            quote.markToMarketPrice(),
                            "BRL",
                            "MARK_TO_MARKET",
                            "Tesouro Transparente PU Base Manha (D0)",
                            quote.referenceDate().atStartOfDay().toInstant(ZoneOffset.UTC),
                            observedAt);
                    switch (outcome) {
                        case CREATED -> inserted++;
                        case UPDATED -> updated++;
                        case UNCHANGED -> skipped++;
                    }
                } catch (RuntimeException exception) {
                    failed++;
                    log.warn("Tesouro Direto record import failed for title '{}' and maturity {}",
                            quote.title(), quote.maturityDate(), exception);
                }
            }

            importRuns.complete(runId, quotes.size(), inserted, updated, skipped, failed);
            TreasuryDirectImportResult result = new TreasuryDirectImportResult(
                    runId, quotes.size(), inserted, updated, skipped, failed);
            log.info("Tesouro Direto import completed: runId={}, received={}, inserted={}, updated={}, skipped={}, failed={}",
                    runId, result.recordsReceived(), inserted, updated, skipped, failed);
            return result;
        } catch (RuntimeException exception) {
            importRuns.fail(runId, exception.getMessage());
            throw exception;
        }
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
                String host = uri.getHost();
                if (!"https".equalsIgnoreCase(uri.getScheme())
                        || !("www.tesourotransparente.gov.br".equalsIgnoreCase(host)
                        || "tesourotransparente.gov.br".equalsIgnoreCase(host))) {
                    throw new IllegalStateException("Unexpected host in Tesouro Transparente CSV resource URL");
                }
                return url;
            }
        }
        throw new IllegalStateException("Tesouro Transparente dataset does not expose the expected CSV resource");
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

    public record TreasuryDirectImportResult(
            UUID runId,
            long recordsReceived,
            long recordsInserted,
            long recordsUpdated,
            long recordsSkipped,
            long recordsFailed) {
    }
}
