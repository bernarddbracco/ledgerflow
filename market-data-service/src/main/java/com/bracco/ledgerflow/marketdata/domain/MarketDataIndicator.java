package com.bracco.ledgerflow.marketdata.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.util.UUID;

@Entity
@Table(name = "market_data_indicators")
public class MarketDataIndicator {
    @Id
    private UUID id;

    @Column(name = "canonical_code", nullable = false, unique = true, length = 100)
    private String canonicalCode;

    @Column(nullable = false, length = 200)
    private String name;

    @Column(nullable = false, length = 40)
    private String unit;

    @Column(nullable = false, length = 30)
    private String periodicity;

    protected MarketDataIndicator() {}

    public MarketDataIndicator(String canonicalCode, String name, String unit, String periodicity) {
        this.id = UUID.randomUUID();
        this.canonicalCode = canonicalCode;
        this.name = name;
        this.unit = unit;
        this.periodicity = periodicity;
    }

    public UUID getId() { return id; }
    public String getCanonicalCode() { return canonicalCode; }
    public String getName() { return name; }
    public String getUnit() { return unit; }
    public String getPeriodicity() { return periodicity; }
}
