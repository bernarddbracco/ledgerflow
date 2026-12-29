package com.bracco.ledgerflow.marketdata.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "market_data_providers")
public class MarketDataProvider {
    @Id
    @Column(nullable = false, length = 50)
    private String code;

    @Column(name = "display_name", nullable = false, length = 150)
    private String displayName;

    @Column(name = "base_url", length = 500)
    private String baseUrl;

    @Column(name = "access_model", nullable = false, length = 40)
    private String accessModel;

    @Column(nullable = false)
    private boolean enabled;

    protected MarketDataProvider() {}

    public String getCode() { return code; }
    public String getDisplayName() { return displayName; }
    public String getBaseUrl() { return baseUrl; }
    public String getAccessModel() { return accessModel; }
    public boolean isEnabled() { return enabled; }
}
