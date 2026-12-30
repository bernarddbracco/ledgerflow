package com.bracco.ledgerflow.marketdata.domain;

import java.time.Instant;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface MarketDataImportRunRepository extends JpaRepository<MarketDataImportRun, UUID> {
    org.springframework.data.domain.Page<MarketDataImportRun> findAllByOrderByStartedAtDesc(Pageable pageable);

    java.util.List<MarketDataImportRun> findAllByStatusAndStartedAtBefore(String status, Instant cutoff);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            update MarketDataImportRun run
               set run.status = 'RUNNING',
                   run.processingLeaseUntil = :leaseUntil
             where run.id = :id
               and (run.status = 'QUEUED'
                    or (run.status = 'RUNNING'
                        and (run.processingLeaseUntil is null or run.processingLeaseUntil < :now)))
            """)
    int claimForProcessing(@Param("id") UUID id, @Param("now") Instant now,
            @Param("leaseUntil") Instant leaseUntil);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            update MarketDataImportRun run
               set run.status = 'QUEUED',
                   run.processingLeaseUntil = null
             where run.id = :id and run.status = 'RUNNING'
            """)
    int releaseForRetry(@Param("id") UUID id);
}
