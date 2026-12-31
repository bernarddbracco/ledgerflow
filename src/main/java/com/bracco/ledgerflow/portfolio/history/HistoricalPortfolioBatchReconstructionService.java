package com.bracco.ledgerflow.portfolio.history;

import com.bracco.ledgerflow.portfolio.ValuationPriceSelection;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.Executor;
import java.util.function.Consumer;
import java.util.function.Function;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/**
 * Runs independent portfolios concurrently in bounded waves. Each portfolio
 * receives its own transaction, engine state and output consumer.
 */
@Service
public class HistoricalPortfolioBatchReconstructionService {
    private final HistoricalPositionReconstructionService reconstruction;
    private final Executor executor;
    private final int maxConcurrentPortfolios;

    public HistoricalPortfolioBatchReconstructionService(
            HistoricalPositionReconstructionService reconstruction,
            @Qualifier("historicalSnapshotExecutor") Executor executor,
            @Value("${ledgerflow.snapshot.max-concurrent-portfolios:2}") int maxConcurrentPortfolios) {
        this.reconstruction = reconstruction;
        this.executor = executor;
        if (maxConcurrentPortfolios < 1 || maxConcurrentPortfolios > 8) {
            throw new IllegalArgumentException("Snapshot worker count must be between 1 and 8");
        }
        this.maxConcurrentPortfolios = maxConcurrentPortfolios;
    }

    public List<HistoricalPositionReconstructionService.ReconstructionResult> reconstructPortfolios(
            UUID ownerId,
            List<UUID> portfolioIds,
            LocalDate fromDate,
            LocalDate toDate,
            ValuationPriceSelection.Policy pricePolicy,
            Function<UUID, Consumer<DailyPositionSnapshot>> consumerFactory) {
        Objects.requireNonNull(ownerId, "Owner id is required");
        Objects.requireNonNull(portfolioIds, "Portfolio ids are required");
        Objects.requireNonNull(fromDate, "From date is required");
        Objects.requireNonNull(toDate, "To date is required");
        Objects.requireNonNull(pricePolicy, "Price policy is required");
        Objects.requireNonNull(consumerFactory, "Consumer factory is required");
        if (toDate.isBefore(fromDate)) {
            throw new IllegalArgumentException("To date cannot precede from date");
        }
        if (portfolioIds.stream().anyMatch(Objects::isNull)
                || new HashSet<>(portfolioIds).size() != portfolioIds.size()) {
            throw new IllegalArgumentException("Portfolio ids must be non-null and unique");
        }

        List<HistoricalPositionReconstructionService.ReconstructionResult> results = new ArrayList<>();
        for (int offset = 0; offset < portfolioIds.size(); offset += maxConcurrentPortfolios) {
            List<UUID> wave = portfolioIds.subList(
                    offset, Math.min(offset + maxConcurrentPortfolios, portfolioIds.size()));
            List<CompletableFuture<HistoricalPositionReconstructionService.ReconstructionResult>> tasks =
                    new ArrayList<>(wave.size());
            for (UUID portfolioId : wave) {
                tasks.add(CompletableFuture.supplyAsync(
                        () -> reconstruction.reconstructPortfolio(
                                ownerId, portfolioId, fromDate, toDate, pricePolicy,
                                consumerFactory.apply(portfolioId)),
                        executor));
            }
            try {
                for (CompletableFuture<HistoricalPositionReconstructionService.ReconstructionResult> task : tasks) {
                    results.add(task.join());
                }
            } catch (CompletionException exception) {
                tasks.forEach(task -> task.cancel(true));
                Throwable cause = exception.getCause() == null ? exception : exception.getCause();
                if (cause instanceof RuntimeException runtimeException) {
                    throw runtimeException;
                }
                throw new IllegalStateException("Portfolio historical reconstruction failed", cause);
            }
        }
        return List.copyOf(results);
    }
}
