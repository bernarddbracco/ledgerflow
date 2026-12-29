package com.bracco.ledgerflow.marketdata.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

@Entity
@Table(name = "market_data_indicator_observations")
public class MarketDataIndicatorObservation {
    @Id
    private UUID id;

    @ManyToOne(optional = false)
    @JoinColumn(name = "indicator_id", nullable = false)
    private MarketDataIndicator indicator;

    @Column(name = "provider_code", nullable = false, length = 50)
    private String providerCode;

    @Column(name = "source_record_key", nullable = false, length = 250)
    private String sourceRecordKey;

    @Column(name = "provider_reference", length = 250)
    private String providerReference;

    @Column(name = "reference_date", nullable = false)
    private LocalDate referenceDate;

    @Column(nullable = false, precision = 24, scale = 12)
    private BigDecimal value;

    @Column(nullable = false, length = 40)
    private String unit;

    @Column(length = 500)
    private String methodology;

    @Column(name = "observed_at", nullable = false)
    private Instant observedAt;

    @Column(name = "recorded_at", nullable = false, insertable = false, updatable = false)
    private Instant recordedAt;

    protected MarketDataIndicatorObservation() {}

    public MarketDataIndicatorObservation(MarketDataIndicator indicator, String providerCode,
            String sourceRecordKey, String providerReference, LocalDate referenceDate,
            BigDecimal value, String unit, String methodology, Instant observedAt) {
        this.id = UUID.randomUUID();
        this.indicator = indicator;
        this.providerCode = providerCode;
        this.sourceRecordKey = sourceRecordKey;
        this.providerReference = providerReference;
        this.referenceDate = referenceDate;
        this.value = value;
        this.unit = unit;
        this.methodology = methodology;
        this.observedAt = observedAt;
    }

    public boolean revise(BigDecimal newValue, String newUnit, String newMethodology,
            String newProviderReference, Instant newObservedAt) {
        boolean changed = value.compareTo(newValue) != 0 || !unit.equals(newUnit)
                || (methodology == null ? newMethodology != null : !methodology.equals(newMethodology))
                || (providerReference == null ? newProviderReference != null
                        : !providerReference.equals(newProviderReference));
        observedAt = newObservedAt;
        if (!changed) return false;
        value = newValue;
        unit = newUnit;
        methodology = newMethodology;
        providerReference = newProviderReference;
        return true;
    }

    public UUID getId() { return id; }
    public MarketDataIndicator getIndicator() { return indicator; }
    public String getProviderCode() { return providerCode; }
    public String getSourceRecordKey() { return sourceRecordKey; }
    public LocalDate getReferenceDate() { return referenceDate; }
    public BigDecimal getValue() { return value; }
    public String getUnit() { return unit; }
    public Instant getObservedAt() { return observedAt; }
}
