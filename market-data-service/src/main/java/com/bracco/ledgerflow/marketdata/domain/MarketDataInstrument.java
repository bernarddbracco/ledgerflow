package com.bracco.ledgerflow.marketdata.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import java.time.Instant;
import java.util.UUID;
import java.util.Locale;

@Entity
@Table(name = "market_data_instruments")
public class MarketDataInstrument {
    @Id
    @Column(nullable = false, updatable = false)
    private UUID id;

    @Column(name = "canonical_key", nullable = false, unique = true, length = 200)
    private String canonicalKey;

    @Column(name = "instrument_type", nullable = false, length = 50)
    private String instrumentType;

    @Column(nullable = false, length = 250)
    private String name;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(nullable = false, length = 3, columnDefinition = "char(3)")
    private String currency;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(length = 12, columnDefinition = "char(12)")
    private String isin;

    @Column(nullable = false, length = 20)
    private String status = "ACTIVE";

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected MarketDataInstrument() {}

    public MarketDataInstrument(String canonicalKey, String instrumentType, String name,
            String currency, String isin) {
        this.id = UUID.randomUUID();
        this.canonicalKey = requireText(canonicalKey, "canonicalKey", 200);
        this.instrumentType = requireText(instrumentType, "instrumentType", 50);
        this.name = requireText(name, "name", 250);
        this.currency = requireText(currency, "currency", 3).toUpperCase(Locale.ROOT);
        this.isin = isin == null || isin.isBlank() ? null : isin.trim().toUpperCase(Locale.ROOT);
    }

    @PrePersist
    void onCreate() {
        Instant now = Instant.now();
        if (createdAt == null) createdAt = now;
        updatedAt = now;
    }

    @PreUpdate
    void onUpdate() {
        updatedAt = Instant.now();
    }

    private static String requireText(String value, String field, int max) {
        if (value == null || value.isBlank() || value.trim().length() > max) {
            throw new IllegalArgumentException(field + " is required and must be at most " + max + " characters");
        }
        return value.trim();
    }

    public UUID getId() { return id; }
    public String getCanonicalKey() { return canonicalKey; }
    public String getInstrumentType() { return instrumentType; }
    public String getName() { return name; }
    public String getCurrency() { return currency; }
    public String getIsin() { return isin; }
    public String getStatus() { return status; }
}
