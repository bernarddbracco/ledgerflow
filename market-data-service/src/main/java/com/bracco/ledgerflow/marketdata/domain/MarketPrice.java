package com.bracco.ledgerflow.marketdata.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "market_prices")
public class MarketPrice {
    @Id
    @Column(nullable = false, updatable = false)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "instrument_id", nullable = false)
    private MarketDataInstrument instrument;

    @Column(name = "provider_code", nullable = false, length = 50)
    private String providerCode;

    @Column(name = "source_record_key", nullable = false, length = 250)
    private String sourceRecordKey;

    @Column(name = "provider_reference", length = 250)
    private String providerReference;

    @Column(nullable = false, precision = 24, scale = 10)
    private BigDecimal price;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(nullable = false, length = 3, columnDefinition = "char(3)")
    private String currency;

    @Column(name = "price_type", nullable = false, length = 40)
    private String priceType;

    @Column(length = 500)
    private String methodology;

    @Column(name = "effective_at", nullable = false)
    private Instant effectiveAt;

    @Column(name = "observed_at", nullable = false)
    private Instant observedAt;

    @Column(name = "recorded_at", nullable = false, updatable = false)
    private Instant recordedAt;

    protected MarketPrice() {}

    public MarketPrice(MarketDataInstrument instrument, String providerCode, String sourceRecordKey,
            String providerReference, BigDecimal price, String currency, String priceType,
            String methodology, Instant effectiveAt, Instant observedAt) {
        this.id = UUID.randomUUID();
        this.instrument = instrument;
        this.providerCode = providerCode;
        this.sourceRecordKey = sourceRecordKey;
        this.providerReference = providerReference;
        this.price = price;
        this.currency = currency;
        this.priceType = priceType;
        this.methodology = methodology;
        this.effectiveAt = effectiveAt;
        this.observedAt = observedAt;
    }

    @PrePersist
    void onCreate() {
        if (recordedAt == null) recordedAt = Instant.now();
    }

    public boolean revise(BigDecimal newPrice, String newCurrency, String newPriceType,
            String newMethodology, Instant newEffectiveAt, Instant newObservedAt, String newProviderReference) {
        boolean changed = price.compareTo(newPrice) != 0
                || !currency.equals(newCurrency)
                || !priceType.equals(newPriceType)
                || !effectiveAt.equals(newEffectiveAt)
                || (methodology == null ? newMethodology != null : !methodology.equals(newMethodology));
        this.observedAt = newObservedAt;
        this.providerReference = newProviderReference;
        if (!changed) return false;
        this.price = newPrice;
        this.currency = newCurrency;
        this.priceType = newPriceType;
        this.methodology = newMethodology;
        this.effectiveAt = newEffectiveAt;
        return true;
    }

    public UUID getId() { return id; }
    public MarketDataInstrument getInstrument() { return instrument; }
    public String getProviderCode() { return providerCode; }
    public String getSourceRecordKey() { return sourceRecordKey; }
    public String getProviderReference() { return providerReference; }
    public String getMethodology() { return methodology; }
    public BigDecimal getPrice() { return price; }
    public String getCurrency() { return currency; }
    public String getPriceType() { return priceType; }
    public Instant getEffectiveAt() { return effectiveAt; }
    public Instant getObservedAt() { return observedAt; }
}
