package com.bracco.ledgerflow.marketdata.domain;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface MarketDataIndicatorRepository extends JpaRepository<MarketDataIndicator, UUID> {
    Optional<MarketDataIndicator> findByCanonicalCode(String canonicalCode);
}
