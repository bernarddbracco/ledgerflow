package com.bracco.ledgerflow.portfolio;

import java.time.LocalDate;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class PortfolioSnapshotRecalculationRunService {
    private final PortfolioRepository portfolioRepository;
    private final PortfolioSnapshotRecalculationRunRepository runRepository;

    public PortfolioSnapshotRecalculationRunService(
            PortfolioRepository portfolioRepository,
            PortfolioSnapshotRecalculationRunRepository runRepository) {
        this.portfolioRepository = portfolioRepository;
        this.runRepository = runRepository;
    }

    @Transactional(readOnly = true)
    public void ensureNoActiveRun(UUID ownerId, UUID portfolioId) {
        if (runRepository.existsByOwnerIdAndPortfolioIdAndStatusIn(ownerId, portfolioId,
                java.util.List.of(PortfolioSnapshotRecalculationStatus.PENDING,
                        PortfolioSnapshotRecalculationStatus.RUNNING))) {
            throw new IllegalStateException("A snapshot recalculation is already running for this portfolio");
        }
    }

    @Transactional
    public PortfolioSnapshotRecalculationRun create(
            UUID ownerId,
            UUID portfolioId,
            LocalDate referenceDateFrom,
            LocalDate referenceDateTo,
            String reason,
            PortfolioSnapshotTriggerType triggerType,
            UUID requestedBy,
            int calculationVersion,
            String idempotencyKey,
            Map<String, Object> sourceWatermark) {
        if (ownerId == null) {
            throw new IllegalArgumentException("Snapshot recalculation owner is required");
        }
        if (portfolioId != null) {
            portfolioRepository.findByIdAndOwnerId(portfolioId, ownerId)
                    .orElseThrow(() -> new PortfolioNotFoundException(portfolioId));
        }
        if (idempotencyKey != null && !idempotencyKey.isBlank()) {
            var existing = runRepository.findByOwnerIdAndIdempotencyKey(ownerId, idempotencyKey);
            if (existing.isPresent()) {
                PortfolioSnapshotRecalculationRun run = existing.get();
                boolean sameRequest = java.util.Objects.equals(run.getPortfolioId(), portfolioId)
                        && run.getReferenceDateFrom().equals(referenceDateFrom)
                        && run.getReferenceDateTo().equals(referenceDateTo)
                        && run.getReason().equals(reason == null ? null : reason.trim())
                        && run.getTriggerType() == triggerType
                        && java.util.Objects.equals(run.getRequestedBy(), requestedBy)
                        && run.getCalculationVersion() == calculationVersion
                        && run.getSourceWatermark().equals(sourceWatermark == null ? Map.of() : sourceWatermark);
                if (!sameRequest) {
                    throw new IllegalStateException(
                            "The idempotency key was already used for a different snapshot recalculation request");
                }
                return run;
            }
        }

        PortfolioSnapshotRecalculationRun run = new PortfolioSnapshotRecalculationRun(
                ownerId, portfolioId, referenceDateFrom, referenceDateTo, reason, triggerType,
                requestedBy, calculationVersion, idempotencyKey, sourceWatermark);
        return runRepository.saveAndFlush(run);
    }

    @Transactional
    public PortfolioSnapshotRecalculationRun start(UUID ownerId, UUID runId) {
        PortfolioSnapshotRecalculationRun run = requireRunForUpdate(ownerId, runId);
        run.start();
        return runRepository.saveAndFlush(run);
    }

    @Transactional
    public PortfolioSnapshotRecalculationRun updateProgress(
            UUID ownerId, UUID runId, int affectedPositions, int createdVersions) {
        PortfolioSnapshotRecalculationRun run = requireRunForUpdate(ownerId, runId);
        run.updateProgress(affectedPositions, createdVersions);
        return runRepository.saveAndFlush(run);
    }

    @Transactional
    public PortfolioSnapshotRecalculationRun complete(
            UUID ownerId, UUID runId, int affectedPositions, int createdVersions) {
        PortfolioSnapshotRecalculationRun run = requireRunForUpdate(ownerId, runId);
        run.complete(affectedPositions, createdVersions);
        return runRepository.saveAndFlush(run);
    }

    @Transactional
    public PortfolioSnapshotRecalculationRun fail(UUID ownerId, UUID runId, String details) {
        PortfolioSnapshotRecalculationRun run = requireRunForUpdate(ownerId, runId);
        run.fail(details);
        return runRepository.saveAndFlush(run);
    }

    @Transactional(readOnly = true)
    public PortfolioSnapshotRecalculationRun get(UUID ownerId, UUID runId) {
        return requireRun(ownerId, runId);
    }


    private PortfolioSnapshotRecalculationRun requireRunForUpdate(UUID ownerId, UUID runId) {
        if (ownerId == null || runId == null) {
            throw new IllegalArgumentException("Snapshot recalculation owner and run are required");
        }
        return runRepository.findByIdAndOwnerIdForUpdate(runId, ownerId)
                .orElseThrow(() -> new IllegalArgumentException(
                        "Snapshot recalculation run was not found for this owner"));
    }

    private PortfolioSnapshotRecalculationRun requireRun(UUID ownerId, UUID runId) {
        if (ownerId == null || runId == null) {
            throw new IllegalArgumentException("Snapshot recalculation owner and run are required");
        }
        return runRepository.findByIdAndOwnerId(runId, ownerId)
                .orElseThrow(() -> new IllegalArgumentException(
                        "Snapshot recalculation run was not found for this owner"));
    }
}
