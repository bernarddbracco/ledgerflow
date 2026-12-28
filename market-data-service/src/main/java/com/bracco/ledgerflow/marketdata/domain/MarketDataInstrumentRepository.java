package com.bracco.ledgerflow.marketdata.domain;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface MarketDataInstrumentRepository extends JpaRepository<MarketDataInstrument, UUID> {
    Optional<MarketDataInstrument> findByCanonicalKey(String canonicalKey);
}
