package com.bracco.ledgerflow.marketdata.domain;

import com.bracco.ledgerflow.marketdata.outbox.MarketDataOutboxService;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class MarketDataIndicatorImportService {
    private final MarketDataProviderRepository providers;
    private final MarketDataIndicatorRepository indicators;
    private final MarketDataIndicatorProviderSeriesRepository series;
    private final MarketDataIndicatorObservationRepository observations;
    private final MarketDataOutboxService outbox;

    public MarketDataIndicatorImportService(MarketDataProviderRepository providers,
            MarketDataIndicatorRepository indicators,
            MarketDataIndicatorProviderSeriesRepository series,
            MarketDataIndicatorObservationRepository observations,
            MarketDataOutboxService outbox) {
        this.providers = providers;
        this.indicators = indicators;
        this.series = series;
        this.observations = observations;
        this.outbox = outbox;
    }

    @Transactional
    public ImportOutcome importObservation(String providerCode, String canonicalCode, String name, String unit,
            String periodicity, String externalSeriesCode, LocalDate referenceDate,
            BigDecimal value, String methodology, Instant observedAt) {
        var provider = providers.findById(providerCode)
                .orElseThrow(() -> new IllegalStateException("Unknown market-data provider: " + providerCode));
        if (!provider.isEnabled()) throw new IllegalStateException("Market-data provider is disabled: " + providerCode);
        if (referenceDate == null || value == null || observedAt == null || unit == null || unit.isBlank()) {
            throw new IllegalArgumentException("Indicator date, value, unit and observation timestamp are required");
        }
        MarketDataIndicator indicator = indicators.findByCanonicalCode(canonicalCode)
                .orElseGet(() -> indicators.save(new MarketDataIndicator(canonicalCode, name, unit, periodicity)));
        var providerSeries = series.findByProviderCodeAndExternalSeriesCode(providerCode, externalSeriesCode);
        if (providerSeries.isPresent()
                && !providerSeries.get().getIndicator().getId().equals(indicator.getId())) {
            throw new IllegalStateException("Provider series is already mapped to another canonical indicator");
        }
        if (providerSeries.isEmpty()) {
            series.save(new MarketDataIndicatorProviderSeries(indicator, providerCode, externalSeriesCode));
        }

        String sourceRecordKey = externalSeriesCode + "|" + referenceDate;
        var existing = observations.findByProviderCodeAndSourceRecordKey(providerCode, sourceRecordKey);
        if (existing.isPresent()) {
            MarketDataIndicatorObservation stored = existing.get();
            if (!stored.getIndicator().getId().equals(indicator.getId())) {
                throw new IllegalStateException("BCB source record key is already assigned to another indicator");
            }
            boolean changed = stored.revise(value, unit, methodology, externalSeriesCode, observedAt);
            observations.save(stored);
            if (!changed) return ImportOutcome.UNCHANGED;
            publish(indicator, stored, "UPDATED");
            return ImportOutcome.UPDATED;
        }

        MarketDataIndicatorObservation created = observations.save(new MarketDataIndicatorObservation(
                indicator, providerCode, sourceRecordKey, externalSeriesCode, referenceDate,
                value, unit, methodology, observedAt));
        publish(indicator, created, "CREATED");
        return ImportOutcome.CREATED;
    }

    private void publish(MarketDataIndicator indicator, MarketDataIndicatorObservation observation,
            String changeType) {
        outbox.record("market.indicator.observation.updated", "MarketDataIndicator",
                indicator.getId().toString(), Map.of(
                        "changeType", changeType,
                        "indicatorId", indicator.getId(),
                        "canonicalCode", indicator.getCanonicalCode(),
                        "indicatorName", indicator.getName(),
                        "providerCode", observation.getProviderCode(),
                        "sourceRecordKey", observation.getSourceRecordKey(),
                        "referenceDate", observation.getReferenceDate(),
                        "value", observation.getValue(),
                        "unit", observation.getUnit(),
                        "observedAt", observation.getObservedAt()));
    }

    public enum ImportOutcome { CREATED, UPDATED, UNCHANGED }
}
