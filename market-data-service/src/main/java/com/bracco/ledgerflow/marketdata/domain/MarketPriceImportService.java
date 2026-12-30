package com.bracco.ledgerflow.marketdata.domain;

import com.bracco.ledgerflow.marketdata.outbox.MarketDataOutboxService;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class MarketPriceImportService {
    private final MarketDataProviderRepository providers;
    private final MarketDataInstrumentRepository instruments;
    private final MarketPriceRepository prices;
    private final MarketDataInstrumentIdentifierRepository identifiers;
    private final MarketDataOutboxService outbox;

    public MarketPriceImportService(MarketDataProviderRepository providers,
            MarketDataInstrumentRepository instruments, MarketPriceRepository prices,
            MarketDataInstrumentIdentifierRepository identifiers, MarketDataOutboxService outbox) {
        this.providers = providers;
        this.instruments = instruments;
        this.prices = prices;
        this.identifiers = identifiers;
        this.outbox = outbox;
    }

    @Transactional
    public ImportOutcome importPrice(UUID instrumentId, String providerCode, String sourceRecordKey,
            String providerReference, BigDecimal price, String currency, String priceType,
            String methodology, Instant effectiveAt, Instant observedAt) {
        MarketDataInstrument instrument = instruments.findById(instrumentId)
                .orElseThrow(() -> new IllegalArgumentException("Unknown market-data instrument: " + instrumentId));
        var provider = providers.findById(providerCode)
                .orElseThrow(() -> new IllegalArgumentException("Unknown market-data provider: " + providerCode));
        if (!provider.isEnabled()) {
            throw new IllegalStateException("Market-data provider is disabled: " + providerCode);
        }
        validate(price, currency, sourceRecordKey, providerReference, priceType, methodology, effectiveAt, observedAt);

        var existing = prices.findByProviderCodeAndSourceRecordKey(providerCode, sourceRecordKey);
        if (existing.isPresent()) {
            MarketPrice stored = existing.get();
            if (!stored.getInstrument().getId().equals(instrumentId)) {
                throw new IllegalStateException("Provider source record key is already assigned to another instrument");
            }
            boolean changed = stored.revise(price, currency, priceType, methodology,
                    effectiveAt, observedAt, providerReference);
            prices.save(stored);
            if (!changed) {
                // Treasury imports are deliberately replayable: Core may have moved an earlier
                // event to its DLT before a consumer fix was deployed. Re-running the same
                // daily import must be able to republish the unchanged latest quote.
                if ("TESOURO_DIRETO".equals(providerCode)) {
                    publishPriceEvent(instrument, stored, "REPLAYED");
                }
                return ImportOutcome.UNCHANGED;
            }
            publishPriceEvent(instrument, stored, "UPDATED");
            return ImportOutcome.UPDATED;
        }

        MarketPrice created = prices.save(new MarketPrice(instrument, providerCode, sourceRecordKey,
                providerReference, price, currency, priceType, methodology, effectiveAt, observedAt));
        publishPriceEvent(instrument, created, "CREATED");
        return ImportOutcome.CREATED;
    }

    private void publishPriceEvent(MarketDataInstrument instrument, MarketPrice price, String changeType) {
        var providerIdentifier = identifiers.findFirstByInstrument_IdAndProviderCode(
                instrument.getId(), price.getProviderCode());
        outbox.record("market.price.updated", "MarketDataInstrument", instrument.getId().toString(),
                Map.ofEntries(
                        Map.entry("changeType", changeType),
                        Map.entry("instrumentId", instrument.getId()),
                        Map.entry("marketDataInstrumentId", instrument.getId()),
                        Map.entry("canonicalKey", instrument.getCanonicalKey()),
                        Map.entry("instrumentType", instrument.getInstrumentType()),
                        Map.entry("instrumentName", instrument.getName()),
                        Map.entry("isin", instrument.getIsin() == null ? "" : instrument.getIsin()),
                        Map.entry("providerCode", price.getProviderCode()),
                        Map.entry("providerIdentifier", providerIdentifier.map(MarketDataInstrumentIdentifier::getExternalIdentifier).orElse("")),
                        Map.entry("identifierType", providerIdentifier.map(MarketDataInstrumentIdentifier::getIdentifierType).orElse("")),
                        Map.entry("sourceRecordKey", price.getSourceRecordKey()),
                        Map.entry("providerReference", price.getProviderReference() == null ? "" : price.getProviderReference()),
                        Map.entry("methodology", price.getMethodology() == null ? "" : price.getMethodology()),
                        Map.entry("price", price.getPrice()),
                        Map.entry("currency", price.getCurrency()),
                        Map.entry("priceType", price.getPriceType()),
                        Map.entry("effectiveAt", price.getEffectiveAt()),
                        Map.entry("observedAt", price.getObservedAt())));
    }

    private void validate(BigDecimal price, String currency, String sourceRecordKey,
            String providerReference, String priceType, String methodology,
            Instant effectiveAt, Instant observedAt) {
        if (price == null || price.signum() <= 0) throw new IllegalArgumentException("Price must be positive");
        if (currency == null || !currency.matches("[A-Z]{3}")) {
            throw new IllegalArgumentException("Currency must be a three-letter uppercase code");
        }
        if (sourceRecordKey == null || sourceRecordKey.isBlank() || sourceRecordKey.length() > 250) {
            throw new IllegalArgumentException("Source record key is required and must be at most 250 characters");
        }
        if (effectiveAt == null || observedAt == null) {
            throw new IllegalArgumentException("Effective and observed timestamps are required");
        }
        if (priceType == null || priceType.isBlank() || priceType.length() > 40) {
            throw new IllegalArgumentException("Price type is required and must be at most 40 characters");
        }
        if (methodology != null && methodology.length() > 500) {
            throw new IllegalArgumentException("Methodology must be at most 500 characters");
        }
        if (providerReference != null && providerReference.length() > 250) {
            throw new IllegalArgumentException("Provider reference must be at most 250 characters");
        }
    }

    public enum ImportOutcome { CREATED, UPDATED, UNCHANGED }
}
