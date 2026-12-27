package com.bracco.ledgerflow.instrument;

import com.github.f4b6a3.uuid.UuidCreator;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(
        name = "instrument_prices",
        uniqueConstraints = @UniqueConstraint(
                name = "uk_instrument_prices_source_effective",
                columnNames = {"instrument_id", "source", "effective_at"}
        ),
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

    @Column(name = "effective_at", nullable = false)
    private Instant effectiveAt;

    @Column(name = "recorded_at", nullable = false, updatable = false)
    private Instant recordedAt;

    protected InstrumentPrice() {
    }

    public InstrumentPrice(
            InvestmentInstrument instrument,
            BigDecimal price,
            String currency,
            String source,
            Instant effectiveAt) {
        this.instrument = instrument;
        this.price = price;
        this.currency = currency;
        this.source = source;
        this.effectiveAt = effectiveAt;
    }

    @PrePersist
    protected void onCreate() {
        this.recordedAt = Instant.now();
    }

    public UUID getId() { return id; }
    public InvestmentInstrument getInstrument() { return instrument; }
    public BigDecimal getPrice() { return price; }
    public String getCurrency() { return currency; }
    public String getSource() { return source; }
    public Instant getEffectiveAt() { return effectiveAt; }
    public Instant getRecordedAt() { return recordedAt; }
}
