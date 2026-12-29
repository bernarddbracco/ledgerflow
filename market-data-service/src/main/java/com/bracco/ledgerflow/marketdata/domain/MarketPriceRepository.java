package com.bracco.ledgerflow.marketdata.domain;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface MarketPriceRepository extends JpaRepository<MarketPrice, UUID> {
    Optional<MarketPrice> findByProviderCodeAndSourceRecordKey(String providerCode, String sourceRecordKey);
}
