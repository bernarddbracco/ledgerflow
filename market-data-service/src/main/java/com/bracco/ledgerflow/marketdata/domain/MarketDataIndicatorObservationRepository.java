package com.bracco.ledgerflow.marketdata.domain;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface MarketDataIndicatorObservationRepository
        extends JpaRepository<MarketDataIndicatorObservation, UUID> {
    Optional<MarketDataIndicatorObservation> findByProviderCodeAndSourceRecordKey(
            String providerCode, String sourceRecordKey);
}
