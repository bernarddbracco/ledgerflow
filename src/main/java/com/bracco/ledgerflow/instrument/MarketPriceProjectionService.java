package com.bracco.ledgerflow.instrument;

import com.bracco.ledgerflow.portfolio.PortfolioPosition;
import com.bracco.ledgerflow.portfolio.PortfolioPositionRepository;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import java.util.Locale;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;

@Service
public class MarketPriceProjectionService {

    private static final Logger log = LoggerFactory.getLogger(MarketPriceProjectionService.class);

    private final InvestmentInstrumentRepository instrumentRepository;
    private final InstrumentPriceService priceService;
    private final InstrumentIdentifierRepository identifierRepository;
    private final PortfolioPositionRepository positionRepository;

    public MarketPriceProjectionService(
            InvestmentInstrumentRepository instrumentRepository,
            InstrumentPriceService priceService,
            InstrumentIdentifierRepository identifierRepository,
            PortfolioPositionRepository positionRepository) {
        this.instrumentRepository = instrumentRepository;
        this.priceService = priceService;
        this.identifierRepository = identifierRepository;
        this.positionRepository = positionRepository;
    }

    @Transactional
    public void applyMarketPriceUpdated(JsonNode event) {
        JsonNode data = event.get("data");
        if (data == null || !data.isObject()) {
            throw new IllegalArgumentException("Market price event data is required");
        }

        UUID instrumentId = UUID.fromString(requiredText(data, "instrumentId"));
        UUID eventId = UUID.fromString(requiredText(event, "eventId"));
        BigDecimal price = requiredDecimal(data, "price");
        String currency = requiredText(data, "currency");
        Instant effectiveAt = Instant.parse(requiredText(data, "effectiveAt"));
        Instant eventAt = Instant.parse(requiredText(event, "occurredAt"));

        InvestmentInstrument instrument;
        if (data.has("marketDataInstrumentId")) {
            Optional<InvestmentInstrument> mapped = resolveMarketDataInstrument(data);
            if (mapped.isEmpty()) {
                log.debug("Ignoring market price event for provider instrument not yet onboarded in Core: {}:{}",
                        data.path("providerCode").asString("unknown"),
                        data.path("providerIdentifier").asString("unknown"));
                return;
            }
            instrument = mapped.get();
            String providerCode = requiredText(data, "providerCode");
            String providerReference = data.path("providerReference").asString("");
            if (providerReference.isBlank()) {
                providerReference = data.path("sourceRecordKey").asString("");
            }
            if (providerReference.isBlank()) {
                providerReference = requiredText(data, "providerIdentifier") + ":" + effectiveAt;
            }
            String priceTypeValue = data.path("priceType").asString("MARK_TO_MARKET");
            PriceType priceType = PriceType.valueOf(priceTypeValue);
            PriceOrigin origin = "B3_COTAHIST".equals(providerCode)
                    ? PriceOrigin.LICENSED_PROVIDER : PriceOrigin.OFFICIAL_PROVIDER;
            String methodology = data.path("methodology").asString("");
            InstrumentPrice projectedPrice = priceService.projectProviderPrice(
                    instrument.getId(), price, currency, providerCode, providerReference,
                    origin, priceType, methodology.isBlank() ? null : methodology,
                    effectiveAt, Instant.parse(requiredText(data, "observedAt")));
            price = projectedPrice.getPrice();
            currency = projectedPrice.getCurrency();
        } else {
            instrument = instrumentRepository.findById(instrumentId)
                    .orElseThrow(() -> new InstrumentNotFoundException(instrumentId));
        }
        if (!instrument.getCurrency().equals(currency)) {
            throw new IllegalStateException("Market price currency does not match the instrument currency");
        }

        var positions = positionRepository.findAllByInstrumentIdForUpdate(instrument.getId());
        for (PortfolioPosition position : positions) {
            position.updateMarketPrice(price, currency, effectiveAt, eventId, eventAt);
        }
        if (!positions.isEmpty()) {
            positionRepository.saveAllAndFlush(positions);
        }
    }

    private Optional<InvestmentInstrument> resolveMarketDataInstrument(JsonNode data) {
        String providerCode = requiredText(data, "providerCode");
        String providerIdentifier = requiredText(data, "providerIdentifier");
        if ("TESOURO_DIRETO".equals(providerCode)) {
            Optional<InvestmentInstrument> byExternalIdentifier = identifierRepository
                    .findByKindAndNormalizedValue(InstrumentIdentifier.Kind.MARKET_DATA,
                            ("TESOURO_DIRETO:" + providerIdentifier).toUpperCase(Locale.ROOT))
                    .flatMap(identifier -> instrumentRepository.findById(identifier.getInstrumentId()));
            if (byExternalIdentifier.isPresent()) return byExternalIdentifier;
        }
        String normalizedCode = switch (providerCode) {
            case "CVM" -> "cvm-" + providerIdentifier.replace(':', '-').toLowerCase(Locale.ROOT);
            case "TESOURO_DIRETO" -> "td-" + providerIdentifier.replace(':', '-').toLowerCase(Locale.ROOT);
            case "B3_COTAHIST" -> providerIdentifier.replace(':', '-').toLowerCase(Locale.ROOT);
            default -> requiredText(data, "canonicalKey").replace(':', '-').toLowerCase(Locale.ROOT);
        };
        Optional<InvestmentInstrument> mapped = instrumentRepository.findByNormalizedCode(normalizedCode);
        if (mapped.isEmpty() && "TESOURO_DIRETO".equals(providerCode)) {
            // User-facing bond codes are intuitive family + maturity identifiers.
            // Keep the provider's technical identifier internal to this projection.
            String[] parts = providerIdentifier.split(":", 2);
            if (parts.length == 2 && parts[1].matches("\\d{8}")) {
                String familyCode = switch (parts[0]) {
                    case "SELIC" -> "LFT";
                    case "IPCA" -> "NTN-B-PRINCIPAL";
                    case "IPCA-JS" -> "NTN-B";
                    case "PREFIXADO" -> "LTN";
                    case "PREFIXADO-JS" -> "NTN-F";
                    case "IGPM-JS" -> "NTN-C";
                    case "RENDA" -> "RendA+";
                    case "EDUCA" -> "Educa+";
                    default -> null;
                };
                if (familyCode != null) {
                    mapped = instrumentRepository.findByNormalizedCodeAndMaturityDate(
                            familyCode.toLowerCase(Locale.ROOT),
                            java.time.LocalDate.parse(parts[1], java.time.format.DateTimeFormatter.BASIC_ISO_DATE));
                }
            }
        }
        if (mapped.isEmpty() && "B3_COTAHIST".equals(providerCode)) {
            mapped = instrumentRepository.findByNormalizedCode("b3-" + normalizedCode);
        }
        if (mapped.isPresent() && "B3_COTAHIST".equals(providerCode)) {
            String providerIsin = data.path("isin").asString("");
            String coreIsin = mapped.get().getIsin();
            if (providerIsin.isBlank() || coreIsin == null || !coreIsin.equalsIgnoreCase(providerIsin)) {
                log.debug("Ignoring B3 market price with missing or mismatched ISIN: ticker={}, providerIsin={}",
                        providerIdentifier, providerIsin);
                return Optional.empty();
            }
        }
        return mapped;
    }

    private BigDecimal requiredDecimal(JsonNode node, String field) {
        JsonNode value = node.get(field);
        if (value == null || value.isNull() || (!value.isNumber() && !value.isString())) {
            throw new IllegalArgumentException("Market price event field '" + field + "' must be numeric");
        }
        try {
            return new BigDecimal(value.isString() ? value.asString() : value.toString());
        } catch (NumberFormatException exception) {
            throw new IllegalArgumentException("Market price event field '" + field + "' must be numeric", exception);
        }
    }

    private String requiredText(JsonNode node, String field) {
        JsonNode value = node.get(field);
        if (value == null || !value.isString() || value.asString().isBlank()) {
            throw new IllegalArgumentException("Market price event field '" + field + "' is required");
        }
        return value.asString();
    }
}
