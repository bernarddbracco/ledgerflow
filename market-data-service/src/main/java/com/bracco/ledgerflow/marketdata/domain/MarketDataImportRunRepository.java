package com.bracco.ledgerflow.marketdata.domain;

import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface MarketDataImportRunRepository extends JpaRepository<MarketDataImportRun, UUID> {
    org.springframework.data.domain.Page<MarketDataImportRun> findAllByOrderByStartedAtDesc(Pageable pageable);

}
