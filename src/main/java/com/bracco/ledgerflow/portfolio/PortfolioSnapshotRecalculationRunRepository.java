package com.bracco.ledgerflow.portfolio;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.Collection;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import jakarta.persistence.LockModeType;

public interface PortfolioSnapshotRecalculationRunRepository
        extends JpaRepository<PortfolioSnapshotRecalculationRun, UUID> {

    Optional<PortfolioSnapshotRecalculationRun> findByIdAndOwnerId(UUID id, UUID ownerId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @org.springframework.data.jpa.repository.Query("""
            select run
            from PortfolioSnapshotRecalculationRun run
            where run.id = :id and run.ownerId = :ownerId
            """)
    Optional<PortfolioSnapshotRecalculationRun> findByIdAndOwnerIdForUpdate(
            @org.springframework.data.repository.query.Param("id") UUID id,
            @org.springframework.data.repository.query.Param("ownerId") UUID ownerId);

    Optional<PortfolioSnapshotRecalculationRun> findByOwnerIdAndIdempotencyKey(
            UUID ownerId, String idempotencyKey);

    List<PortfolioSnapshotRecalculationRun> findAllByOwnerIdOrderByCreatedAtDesc(UUID ownerId);

    List<PortfolioSnapshotRecalculationRun> findAllByOwnerIdAndPortfolioIdOrderByCreatedAtDesc(
            UUID ownerId, UUID portfolioId);

    boolean existsByOwnerIdAndPortfolioIdAndStatusIn(
            UUID ownerId, UUID portfolioId, Collection<PortfolioSnapshotRecalculationStatus> statuses);
}
