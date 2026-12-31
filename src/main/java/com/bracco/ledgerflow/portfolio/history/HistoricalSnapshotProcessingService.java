package com.bracco.ledgerflow.portfolio.history;

import com.bracco.ledgerflow.portfolio.PortfolioSnapshotPriceInvalidationService;
import com.bracco.ledgerflow.portfolio.PortfolioSnapshotRecalculationRun;
import com.bracco.ledgerflow.portfolio.PortfolioSnapshotRecalculationRunService;
import com.bracco.ledgerflow.portfolio.PortfolioSnapshotTriggerType;
import com.bracco.ledgerflow.portfolio.ValuationPriceSelection;
import java.time.LocalDate;
import java.util.Map;
import java.util.UUID;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

/** Coordinates explicitly requested manual and targeted snapshot runs. */
@Service
public class HistoricalSnapshotProcessingService {
    private static final int CALCULATION_VERSION = 1;

    private final HistoricalPositionReconstructionService reconstruction;
    private final HistoricalSnapshotBatchPublisher publisher;
    private final PortfolioSnapshotRecalculationRunService runs;
    private final PortfolioSnapshotPriceInvalidationService invalidations;

    public HistoricalSnapshotProcessingService(
            HistoricalPositionReconstructionService reconstruction,
            HistoricalSnapshotBatchPublisher publisher,
            PortfolioSnapshotRecalculationRunService runs,
            PortfolioSnapshotPriceInvalidationService invalidations) {
        this.reconstruction = reconstruction;
        this.publisher = publisher;
        this.runs = runs;
        this.invalidations = invalidations;
    }

    public PortfolioSnapshotRecalculationRun requestManualRun(
            UUID ownerId, UUID portfolioId, LocalDate endDate) {
        if (endDate == null) {
            throw new IllegalArgumentException("Snapshot end date is required");
        }
        runs.ensureNoActiveRun(ownerId, portfolioId);
        LocalDate firstDate = reconstruction.findFirstSourceDate(ownerId, portfolioId, endDate);
        return runs.create(ownerId, portfolioId, firstDate, endDate,
                "Manual historical position snapshot processing",
                PortfolioSnapshotTriggerType.MANUAL, ownerId, CALCULATION_VERSION,
                UUID.randomUUID().toString(),
                Map.of("engine", "historical-position-engine", "calculationVersion", CALCULATION_VERSION));
    }

    public PortfolioSnapshotRecalculationRun requestPriceCorrectionRun(
            UUID ownerId, UUID portfolioId, UUID instrumentId, LocalDate fromDate,
            LocalDate endDate, UUID changedPriceId, String reason) {
        if (fromDate == null || endDate == null || fromDate.isAfter(endDate) || instrumentId == null) {
            throw new IllegalArgumentException("Targeted price recalculation scope is invalid");
        }
        runs.ensureNoActiveRun(ownerId, portfolioId);
        String idempotencyKey = UUID.randomUUID().toString();
        return runs.create(ownerId, portfolioId, fromDate, endDate,
                reason == null || reason.isBlank() ? "Historical price correction" : reason,
                PortfolioSnapshotTriggerType.PRICE_CORRECTION, ownerId, CALCULATION_VERSION,
                idempotencyKey, Map.of("instrumentId", instrumentId.toString(),
                        "changedPriceId", changedPriceId == null ? "" : changedPriceId.toString()));
    }

    @Async("historicalSnapshotExecutor")
    public void executeInstrument(UUID ownerId, UUID portfolioId, UUID instrumentId, UUID runId,
            UUID changedPriceId, LocalDate fromDate, LocalDate endDate) {
        if (!startRun(ownerId, runId)) return;
        try {
            HistoricalSnapshotBatchPublisher.BoundedConsumer consumer = newConsumer(ownerId, portfolioId, runId);
            reconstruction.reconstructInstrument(ownerId, portfolioId, instrumentId, fromDate, endDate,
                    ValuationPriceSelection.Policy.PREFER_PERSONAL, consumer);
            consumer.flush();
            publisher.promote(ownerId, portfolioId, runId, CALCULATION_VERSION);
            invalidations.complete(ownerId, portfolioId, instrumentId, runId, changedPriceId);
        } catch (Exception failure) {
            failRun(ownerId, portfolioId, runId, failure);
        }
    }

    @Async("historicalSnapshotExecutor")
    public void execute(UUID ownerId, UUID portfolioId, UUID runId,
            LocalDate fromDate, LocalDate endDate) {
        if (!startRun(ownerId, runId)) return;
        try {
            HistoricalSnapshotBatchPublisher.BoundedConsumer consumer = newConsumer(ownerId, portfolioId, runId);
            reconstruction.reconstructPortfolio(ownerId, portfolioId, fromDate, endDate,
                    ValuationPriceSelection.Policy.PREFER_PERSONAL, consumer);
            consumer.flush();
            publisher.promote(ownerId, portfolioId, runId, CALCULATION_VERSION);
        } catch (Exception failure) {
            failRun(ownerId, portfolioId, runId, failure);
        }
    }

    private HistoricalSnapshotBatchPublisher.BoundedConsumer newConsumer(
            UUID ownerId, UUID portfolioId, UUID runId) {
        return new HistoricalSnapshotBatchPublisher.BoundedConsumer(
                ownerId, portfolioId, runId, publisher,
                (processed, created) -> runs.updateProgress(ownerId, runId, processed, created));
    }

    private boolean startRun(UUID ownerId, UUID runId) {
        try {
            runs.start(ownerId, runId);
            return true;
        } catch (IllegalStateException alreadyStarted) {
            return false;
        }
    }

    private void failRun(UUID ownerId, UUID portfolioId, UUID runId, Exception failure) {
        try {
            publisher.discard(ownerId, portfolioId, runId);
        } catch (Exception ignored) {
            // Preserve the original failure; staged rows remain isolated from published snapshots.
        }
        try {
            runs.fail(ownerId, runId, failure.getMessage() == null
                    ? failure.getClass().getSimpleName() : failure.getMessage());
        } catch (Exception ignored) {
            // A promotion may already have committed the completed run.
        }
    }
}
