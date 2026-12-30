package com.bracco.ledgerflow.marketdata.domain;

import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface MarketDataImportRunRepository extends JpaRepository<MarketDataImportRun, UUID> {
    org.springframework.data.domain.Page<MarketDataImportRun> findAllByOrderByStartedAtDesc(Pageable pageable);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(value = "UPDATE market_data_import_runs SET error_summary = :summary WHERE id = :runId", nativeQuery = true)
    int updateErrorSummary(@Param("runId") UUID runId, @Param("summary") String summary);
}
