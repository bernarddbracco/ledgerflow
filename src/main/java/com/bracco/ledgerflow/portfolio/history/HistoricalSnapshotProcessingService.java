package com.bracco.ledgerflow.portfolio.history;

import com.bracco.ledgerflow.portfolio.PortfolioSnapshotRecalculationRun;
import com.bracco.ledgerflow.portfolio.PortfolioSnapshotRecalculationRunService;
import com.bracco.ledgerflow.portfolio.PortfolioSnapshotTriggerType;
import com.bracco.ledgerflow.portfolio.PortfolioSnapshotPriceInvalidationService;
import com.bracco.ledgerflow.portfolio.ValuationPriceSelection;
import java.time.LocalDate;
import java.util.Map;
import java.util.UUID;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

/** Coordinates an explicitly requested manual snapshot run. */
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
        String idempotencyKey = UUID.nameUUIDFromBytes(("price:" + portfolioId + ":" + instrumentId + ":"
                + fromDate + ":" + endDate + ":" + (changedPriceId == null ? "unknown" : changedPriceId))
                .getBytes(java.nio.charset.StandardCharsets.UTF_8)).toString();
        return runs.create(ownerId, portfolioId, fromDate, endDate,
                reason == null || reason.isBlank() ? "Historical price correction" : reason,
                PortfolioSnapshotTriggerType.PRICE_CORRECTION, ownerId, CALCULATION_VERSION,
                idempotencyKey, Map.of("instrumentId", instrumentId.toString(),
                        "changedPriceId", changedPriceId == null ? "" : changedPriceId.toString()));
    }

    @Async("historicalSnapshotExecutor")
    public void executeInstrument(UUID ownerId, UUID portfolioId, UUID instrumentId, UUID runId,
            UUID changedPriceId, LocalDate fromDate, LocalDate endDate) {
        try {
            runs.start(ownerId, runId);
        } catch (IllegalStateException alreadyStarted) {
            return;
        }
        try {
            HistoricalSnapshotBatchPublisher.BoundedConsumer consumer =
                    new HistoricalSnapshotBatchPublisher.BoundedConsumer(
                            ownerId, portfolioId, runId, CALCULATION_VERSION, publisher,
                            (processed, created) -> runs.updateProgress(ownerId, runId, processed, created));
            HistoricalPositionReconstructionService.ReconstructionResult reconstructed =
                    reconstruction.reconstructInstrument(ownerId, portfolioId, instrumentId, fromDate, endDate,
                            ValuationPriceSelection.Policy.PREFER_PERSONAL, consumer);
            consumer.flush();
            HistoricalSnapshotBatchPublisher.PublicationResult published = consumer.result();
            runs.complete(ownerId, runId, Math.toIntExact(reconstructed.snapshotsEmitted()),
                    published.createdVersions());
            invalidations.complete(ownerId, portfolioId, instrumentId, runId, changedPriceId);
        } catch (Exception failure) {
            try {
                runs.fail(ownerId, runId, failure.getMessage() == null
                        ? failure.getClass().getSimpleName() : failure.getMessage());
            } catch (Exception ignored) {
                // Preserve the original processing failure; the run remains inspectable.
            }
        }
    }

    @Async("historicalSnapshotExecutor")
    public void execute(UUID ownerId, UUID portfolioId, UUID runId,
            LocalDate fromDate, LocalDate endDate) {
        try {
            runs.start(ownerId, runId);
        } catch (IllegalStateException alreadyStarted) {
            return;
        }
        try {
            HistoricalSnapshotBatchPublisher.BoundedConsumer consumer =
                    new HistoricalSnapshotBatchPublisher.BoundedConsumer(
                            ownerId, portfolioId, runId, CALCULATION_VERSION, publisher,
                            (processed, created) -> runs.updateProgress(ownerId, runId, processed, created));
            HistoricalPositionReconstructionService.ReconstructionResult reconstructed =
                    reconstruction.reconstructPortfolio(ownerId, portfolioId, fromDate, endDate,
                            ValuationPriceSelection.Policy.PREFER_PERSONAL, consumer);
            consumer.flush();
            HistoricalSnapshotBatchPublisher.PublicationResult published = consumer.result();
            runs.complete(ownerId, runId, Math.toIntExact(reconstructed.snapshotsEmitted()),
                    published.createdVersions());
        } catch (Exception failure) {
            try {
                runs.fail(ownerId, runId, failure.getMessage() == null
                        ? failure.getClass().getSimpleName() : failure.getMessage());
            } catch (Exception ignored) {
                // Preserve the original processing failure; the run remains inspectable.
            }
        }
    }
}
