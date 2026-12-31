package com.bracco.ledgerflow.portfolio;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PortfolioSnapshotRecalculationRunRepository
        extends JpaRepository<PortfolioSnapshotRecalculationRun, UUID> {

    Optional<PortfolioSnapshotRecalculationRun> findByIdAndOwnerId(UUID id, UUID ownerId);

    Optional<PortfolioSnapshotRecalculationRun> findByOwnerIdAndIdempotencyKey(
            UUID ownerId, String idempotencyKey);

    List<PortfolioSnapshotRecalculationRun> findAllByOwnerIdOrderByCreatedAtDesc(UUID ownerId);

    List<PortfolioSnapshotRecalculationRun> findAllByOwnerIdAndPortfolioIdOrderByCreatedAtDesc(
            UUID ownerId, UUID portfolioId);
}
