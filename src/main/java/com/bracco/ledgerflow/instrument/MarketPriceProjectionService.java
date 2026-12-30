package com.bracco.ledgerflow.instrument;

import com.bracco.ledgerflow.portfolio.PortfolioPosition;
import com.bracco.ledgerflow.portfolio.PortfolioPositionRepository;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import java.util.Optional;
import java.util.Locale;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;

@Service
public class MarketPriceProjectionService {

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
            instrument = resolveMarketDataInstrument(data).orElseThrow();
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
        if ("CVM".equals(providerCode)) {
            String identifierType = data.path("identifierType").asString("");
            InstrumentIdentifier.Kind cvmKind = switch (identifierType) {
                case "CVM_FUND_REGISTRATION", "ID_REGISTRO_FUNDO" ->
                        InstrumentIdentifier.Kind.CVM_FUND_REGISTRATION;
                case "CVM_CLASS_REGISTRATION", "ID_REGISTRO_CLASSE" ->
                        InstrumentIdentifier.Kind.CVM_CLASS_REGISTRATION;
                case "CVM_SUBCLASS", "ID_SUBCLASSE" ->
                        InstrumentIdentifier.Kind.CVM_SUBCLASS;
                default -> null;
            };
            if (cvmKind != null) {
                Optional<InvestmentInstrument> byCvmRegistration = identifierRepository
                        .findByKindAndNormalizedValue(cvmKind, providerIdentifier.toUpperCase(Locale.ROOT))
                        .flatMap(identifier -> instrumentRepository.findById(identifier.getInstrumentId()));
                if (byCvmRegistration.isPresent()) return byCvmRegistration;
            }
        }
        if ("TESOURO_DIRETO".equals(providerCode)) {
            Optional<InvestmentInstrument> byExternalIdentifier = identifierRepository
                    .findByKindAndNormalizedValue(InstrumentIdentifier.Kind.MARKET_DATA,
                            ("TESOURO_DIRETO:" + providerIdentifier).toUpperCase(Locale.ROOT))
                    .flatMap(identifier -> instrumentRepository.findById(identifier.getInstrumentId()));
            if (byExternalIdentifier.isPresent()) return byExternalIdentifier;
        }
        String normalizedCode = switch (providerCode) {
            case "CVM" -> {
                String identifierType = data.path("identifierType").asString("");
                String prefix = switch (identifierType) {
                    case "CVM_FUND_REGISTRATION", "ID_REGISTRO_FUNDO" -> "cvm-f-";
                    case "CVM_CLASS_REGISTRATION", "ID_REGISTRO_CLASSE" -> "cvm-c-";
                    case "CVM_SUBCLASS", "ID_SUBCLASSE" -> "cvm-s-";
                    default -> "cvm-";
                };
                yield prefix + providerIdentifier.replace(':', '-').toLowerCase(Locale.ROOT);
            }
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
        if (mapped.isEmpty() && "B3_COTAHIST".equals(providerCode)) {
            mapped = identifierRepository.findByKindAndNormalizedValue(
                            InstrumentIdentifier.Kind.CODE, normalizedCode)
                    .flatMap(identifier -> instrumentRepository.findById(identifier.getInstrumentId()));
        }
        if (mapped.isEmpty() && "B3_COTAHIST".equals(providerCode)) {
            String providerIsin = data.path("isin").asString("");
            if (!providerIsin.isBlank()) mapped = instrumentRepository.findByIsin(providerIsin);
        }
        if (mapped.isPresent() && "B3_COTAHIST".equals(providerCode)) {
            String providerIsin = data.path("isin").asString("");
            String coreIsin = mapped.get().getIsin();
            if (providerIsin.isBlank() || coreIsin == null || !coreIsin.equalsIgnoreCase(providerIsin)) {
                throw new UnmappedMarketDataInstrumentException(
                        providerCode, providerIdentifier, data.path("canonicalKey").asString(""),
                        "IDENTIFIER_MISMATCH");
            }
        }
        if (mapped.isEmpty()) {
            throw new UnmappedMarketDataInstrumentException(
                    providerCode, providerIdentifier, data.path("canonicalKey").asString(""),
                    "INSTRUMENT_NOT_ONBOARDED");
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
