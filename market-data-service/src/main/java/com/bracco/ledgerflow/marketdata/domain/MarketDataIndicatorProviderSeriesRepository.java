package com.bracco.ledgerflow.marketdata.domain;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface MarketDataIndicatorProviderSeriesRepository
        extends JpaRepository<MarketDataIndicatorProviderSeries, UUID> {
    Optional<MarketDataIndicatorProviderSeries> findByProviderCodeAndExternalSeriesCode(
            String providerCode, String externalSeriesCode);
}
