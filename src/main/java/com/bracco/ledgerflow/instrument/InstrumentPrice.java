package com.bracco.ledgerflow.instrument;

import com.github.f4b6a3.uuid.UuidCreator;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(
        name = "instrument_prices",
        indexes = @Index(
                name = "idx_instrument_prices_instrument_effective",
                columnList = "instrument_id,effective_at"
        )
)
public class InstrumentPrice {

    @Id
    @Column(nullable = false, updatable = false)
    private UUID id = UuidCreator.getTimeOrderedEpoch();

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "instrument_id", nullable = false, updatable = false)
    private InvestmentInstrument instrument;

    @Column(nullable = false, precision = 24, scale = 8)
    private BigDecimal price;

    @Column(nullable = false, length = 3)
    private String currency;

    @Column(nullable = false, length = 40)
    private String source;

    @Enumerated(EnumType.STRING)
    @Column(length = 24)
    private PriceOrigin origin;

    @Enumerated(EnumType.STRING)
    @Column(name = "price_type", length = 24)
    private PriceType priceType;

    @Column(name = "provider_reference", length = 120)
    private String providerReference;

    @Column(length = 100)
    private String methodology;

    @Column(name = "manual_reason", length = 500)
    private String manualReason;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private InstrumentPriceStatus status = InstrumentPriceStatus.ACTIVE;

    @Column(name = "superseded_by_price_id")
    private UUID supersededByPriceId;

    @Column(name = "effective_at", nullable = false)
    private Instant effectiveAt;

    @Column(name = "observed_at")
    private Instant observedAt;

    @Column(name = "recorded_at", nullable = false, updatable = false)
    private Instant recordedAt;

    protected InstrumentPrice() {
    }

    public InstrumentPrice(
            InvestmentInstrument instrument,
            BigDecimal price,
            String currency,
            String source,
            PriceOrigin origin,
            PriceType priceType,
            String providerReference,
            String methodology,
            String manualReason,
            Instant effectiveAt,
            Instant observedAt) {
        this.instrument = instrument;
        this.price = price;
        this.currency = currency;
        this.source = source;
        this.origin = origin;
        this.priceType = priceType;
        this.providerReference = providerReference;
        this.methodology = methodology;
        this.manualReason = manualReason;
        this.effectiveAt = effectiveAt;
        this.observedAt = observedAt;
    }

    /** Backward-compatible constructor for existing domain tests and callers. */
    public InstrumentPrice(
            InvestmentInstrument instrument,
            BigDecimal price,
            String currency,
            String source,
            Instant effectiveAt) {
        this(instrument, price, currency, source, PriceOrigin.MANUAL, PriceType.MANUAL,
                null, null, "Manual price entry", effectiveAt, Instant.now());
    }

    @PrePersist
    protected void onCreate() {
        this.recordedAt = Instant.now();
        if (this.observedAt == null) {
            this.observedAt = this.recordedAt;
        }
    }

    public UUID getId() { return id; }
    public InstrumentPriceStatus getStatus() { return status; }
    public UUID getSupersededByPriceId() { return supersededByPriceId; }

    public void markSuperseded() {
        if (status != InstrumentPriceStatus.ACTIVE) {
            throw new IllegalStateException("Only an active price can be superseded");
        }
        this.status = InstrumentPriceStatus.SUPERSEDED;
    }

    public void linkReplacement(UUID replacementPriceId) {
        if (status != InstrumentPriceStatus.SUPERSEDED || replacementPriceId == null
                || replacementPriceId.equals(id)) {
            throw new IllegalStateException("A superseded price must link to a different replacement price");
        }
        this.supersededByPriceId = replacementPriceId;
    }
    public InvestmentInstrument getInstrument() { return instrument; }
    public BigDecimal getPrice() { return price; }
    public String getCurrency() { return currency; }
    public String getSource() { return source; }
    public PriceOrigin getOrigin() { return origin == null ? PriceOrigin.MANUAL : origin; }
    public PriceType getPriceType() { return priceType == null ? PriceType.MANUAL : priceType; }
    public String getProviderReference() { return providerReference; }
    public String getMethodology() { return methodology; }
    public String getManualReason() { return manualReason; }
    public Instant getEffectiveAt() { return effectiveAt; }
    public Instant getObservedAt() { return observedAt != null ? observedAt : (recordedAt != null ? recordedAt : effectiveAt); }
    public Instant getRecordedAt() { return recordedAt; }
}
