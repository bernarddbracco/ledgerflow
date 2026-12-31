package com.bracco.ledgerflow.portfolio.history;

import com.bracco.ledgerflow.portfolio.PortfolioSnapshotRecalculationRun;
import com.bracco.ledgerflow.portfolio.PortfolioSnapshotRecalculationRunService;
import com.bracco.ledgerflow.portfolio.PortfolioSnapshotTriggerType;
import com.bracco.ledgerflow.portfolio.PortfolioSnapshotQualityStatus;
import com.bracco.ledgerflow.portfolio.PortfolioSnapshotRecalculationStatus;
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

    public HistoricalSnapshotProcessingService(
            HistoricalPositionReconstructionService reconstruction,
            HistoricalSnapshotBatchPublisher publisher,
            PortfolioSnapshotRecalculationRunService runs) {
        this.reconstruction = reconstruction;
        this.publisher = publisher;
        this.runs = runs;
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

    @Async("historicalSnapshotExecutor")
    public void execute(UUID ownerId, UUID portfolioId, UUID runId,
            LocalDate fromDate, LocalDate endDate) {
        try {
            runs.start(ownerId, runId);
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
