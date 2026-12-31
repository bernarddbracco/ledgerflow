package com.bracco.ledgerflow.portfolio;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class PortfolioSnapshotPriceInvalidationTest {

    @Test
    void mergesMultiplePriceChangesUsingEarliestAffectedSnapshotDate() {
        UUID ownerId = UUID.randomUUID();
        UUID portfolioId = UUID.randomUUID();
        UUID instrumentId = UUID.randomUUID();
        UUID firstPriceId = UUID.randomUUID();
        UUID laterPriceId = UUID.randomUUID();
        PortfolioSnapshotPriceInvalidation invalidation = new PortfolioSnapshotPriceInvalidation(
                ownerId, portfolioId, instrumentId,
                LocalDate.of(2026, 1, 22), LocalDate.of(2026, 1, 21),
                firstPriceId, "B3", "Initial correction");

        invalidation.mergeChange(LocalDate.of(2026, 1, 25), LocalDate.of(2026, 1, 24),
                laterPriceId, "B3", "Later correction");

        assertThat(invalidation.getEarliestReferenceDate()).isEqualTo(LocalDate.of(2026, 1, 22));
        assertThat(invalidation.getLatestPriceReferenceDate()).isEqualTo(LocalDate.of(2026, 1, 24));
        assertThat(invalidation.getSourcePriceId()).isEqualTo(laterPriceId);
        assertThat(invalidation.getReason()).isEqualTo("Later correction");
        assertThat(invalidation.getStatus()).isEqualTo("PENDING");
    }

    @Test
    void reopensCompletedInvalidationWhenAnotherPriceCorrectionArrives() {
        UUID ownerId = UUID.randomUUID();
        UUID portfolioId = UUID.randomUUID();
        UUID instrumentId = UUID.randomUUID();
        PortfolioSnapshotPriceInvalidation invalidation = new PortfolioSnapshotPriceInvalidation(
                ownerId, portfolioId, instrumentId,
                LocalDate.of(2026, 1, 22), LocalDate.of(2026, 1, 21),
                UUID.randomUUID(), "PERSONAL", "Initial correction");
        invalidation.complete(UUID.randomUUID());

        invalidation.mergeChange(LocalDate.of(2026, 1, 20), LocalDate.of(2026, 1, 19),
                UUID.randomUUID(), "PERSONAL", "Another correction");

        assertThat(invalidation.getStatus()).isEqualTo("PENDING");
        assertThat(invalidation.getRecalculationRunId()).isNull();
        assertThat(invalidation.getEarliestReferenceDate()).isEqualTo(LocalDate.of(2026, 1, 20));
    }
}
