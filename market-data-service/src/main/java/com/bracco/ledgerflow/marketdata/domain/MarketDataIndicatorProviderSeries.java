package com.bracco.ledgerflow.marketdata.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.LocalDate;
import java.util.UUID;

@Entity
@Table(name = "market_data_indicator_provider_series")
public class MarketDataIndicatorProviderSeries {
    @Id
    private UUID id;

    @ManyToOne(optional = false)
    @JoinColumn(name = "indicator_id", nullable = false)
    private MarketDataIndicator indicator;

    @Column(name = "provider_code", nullable = false, length = 50)
    private String providerCode;

    @Column(name = "external_series_code", nullable = false, length = 150)
    private String externalSeriesCode;

    @Column(name = "valid_from")
    private LocalDate validFrom;

    @Column(name = "valid_to")
    private LocalDate validTo;

    protected MarketDataIndicatorProviderSeries() {}

    public MarketDataIndicatorProviderSeries(MarketDataIndicator indicator, String providerCode,
            String externalSeriesCode) {
        this.id = UUID.randomUUID();
        this.indicator = indicator;
        this.providerCode = providerCode;
        this.externalSeriesCode = externalSeriesCode;
    }

    public UUID getId() { return id; }
    public MarketDataIndicator getIndicator() { return indicator; }
    public String getProviderCode() { return providerCode; }
    public String getExternalSeriesCode() { return externalSeriesCode; }
}
