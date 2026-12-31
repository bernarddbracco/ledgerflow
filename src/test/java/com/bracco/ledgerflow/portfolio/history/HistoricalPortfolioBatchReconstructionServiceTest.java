package com.bracco.ledgerflow.portfolio.history;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.bracco.ledgerflow.portfolio.ValuationPriceSelection;
import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import org.junit.jupiter.api.Test;

class HistoricalPortfolioBatchReconstructionServiceTest {

    @Test
    void processesPortfoliosInBoundedConcurrentWaves() {
        HistoricalPositionReconstructionService reconstruction =
                mock(HistoricalPositionReconstructionService.class);
        ExecutorService executor = Executors.newFixedThreadPool(2);
        CountDownLatch firstWaveStarted = new CountDownLatch(2);
        AtomicInteger active = new AtomicInteger();
        AtomicInteger maximumActive = new AtomicInteger();

        when(reconstruction.reconstructPortfolio(
                any(), any(), any(), any(), any(ValuationPriceSelection.Policy.class), any(Consumer.class)))
                .thenAnswer(invocation -> {
                    int current = active.incrementAndGet();
                    maximumActive.accumulateAndGet(current, Math::max);
                    firstWaveStarted.countDown();
                    try {
                        if (!firstWaveStarted.await(2, TimeUnit.SECONDS)) {
                            throw new AssertionError("Two portfolios should start concurrently in the first wave");
                        }
                        UUID portfolioId = invocation.getArgument(1);
                        return new HistoricalPositionReconstructionService.ReconstructionResult(
                                portfolioId, 0, 0, 0);
                    } finally {
                        active.decrementAndGet();
                    }
                });

        try {
            HistoricalPortfolioBatchReconstructionService service =
                    new HistoricalPortfolioBatchReconstructionService(reconstruction, executor, 2);
            List<UUID> portfolios = List.of(
                    UUID.fromString("20000000-0000-0000-0000-000000000001"),
                    UUID.fromString("20000000-0000-0000-0000-000000000002"),
                    UUID.fromString("20000000-0000-0000-0000-000000000003"));

            List<HistoricalPositionReconstructionService.ReconstructionResult> results =
                    service.reconstructPortfolios(
                            UUID.fromString("10000000-0000-0000-0000-000000000001"),
                            portfolios,
                            LocalDate.of(2026, 1, 1),
                            LocalDate.of(2026, 1, 31),
                            ValuationPriceSelection.Policy.PREFER_PERSONAL,
                            ignored -> snapshot -> { });

            assertThat(results).hasSize(3);
            assertThat(maximumActive.get()).isEqualTo(2);
            assertThat(active.get()).isZero();
        } finally {
            executor.shutdownNow();
        }
    }
}
