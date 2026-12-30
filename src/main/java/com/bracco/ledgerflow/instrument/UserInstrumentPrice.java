package com.bracco.ledgerflow.instrument;

import com.github.f4b6a3.uuid.UuidCreator;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Currency;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;

/** A user-specific price observation, separate from shared provider prices. */
@Entity
@Table(name = "user_instrument_prices")
public class UserInstrumentPrice {

    @Id
    private UUID id = UuidCreator.getTimeOrderedEpoch();
    @Column(name = "user_id", nullable = false, updatable = false)
    private UUID userId;
    @Column(name = "instrument_id", nullable = false, updatable = false)
    private UUID instrumentId;
    @Column(nullable = false, precision = 24, scale = 8, updatable = false)
    private BigDecimal price;
    @Column(nullable = false, length = 3, updatable = false)
    private String currency;
    @Enumerated(EnumType.STRING)
    @Column(name = "price_type", nullable = false, length = 24, updatable = false)
    private PriceType priceType;
    @Column(name = "reference_date", nullable = false, updatable = false)
    private LocalDate referenceDate;
    @Column(name = "recorded_at", nullable = false, updatable = false)
    private Instant recordedAt;
    @Column(nullable = false, length = 40, updatable = false)
    private String origin;
    @Column(nullable = false, length = 500, updatable = false)
    private String reason;
    @Column(name = "superseded_at")
    private Instant supersededAt;

    protected UserInstrumentPrice() {}

    public UserInstrumentPrice(UUID userId, UUID instrumentId, BigDecimal price, String currency,
            PriceType priceType, LocalDate referenceDate, Instant recordedAt, String origin, String reason) {
        this.userId = Objects.requireNonNull(userId);
        this.instrumentId = Objects.requireNonNull(instrumentId);
        if (price == null || price.signum() <= 0 || price.scale() > 8 || price.precision() - price.scale() > 16) {
            throw new IllegalArgumentException("Price must be positive and fit numeric(24,8)");
        }
        this.price = price;
        this.currency = Objects.requireNonNull(currency).trim().toUpperCase(Locale.ROOT);
        Currency.getInstance(this.currency);
        this.priceType = Objects.requireNonNull(priceType);
        this.referenceDate = Objects.requireNonNull(referenceDate);
        this.recordedAt = Objects.requireNonNull(recordedAt);
        this.origin = requiredText(origin, 40, "Origin");
        this.reason = requiredText(reason, 500, "Reason");
    }

    private static String requiredText(String value, int limit, String name) {
        if (value == null || value.isBlank() || value.trim().length() > limit) {
            throw new IllegalArgumentException(name + " is required and must fit its maximum length");
        }
        return value.trim();
    }

    public void supersede(Instant at) {
        Objects.requireNonNull(at);
        if (supersededAt != null || at.isBefore(recordedAt)) {
            throw new IllegalStateException("Price is already superseded or timestamp precedes recording");
        }
        supersededAt = at;
    }

    public UUID getId() { return id; }
    public UUID getUserId() { return userId; }
    public UUID getInstrumentId() { return instrumentId; }
    public BigDecimal getPrice() { return price; }
    public String getCurrency() { return currency; }
    public PriceType getPriceType() { return priceType; }
    public LocalDate getReferenceDate() { return referenceDate; }
    public Instant getRecordedAt() { return recordedAt; }
    public String getOrigin() { return origin; }
    public String getReason() { return reason; }
    public Instant getSupersededAt() { return supersededAt; }
}
