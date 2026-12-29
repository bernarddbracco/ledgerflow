package com.bracco.ledgerflow.marketdata.domain;

import org.springframework.data.jpa.repository.JpaRepository;

public interface MarketDataProviderRepository extends JpaRepository<MarketDataProvider, String> {
}
