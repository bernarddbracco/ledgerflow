package com.bracco.ledgerflow.portfolio;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

class PortfolioSnapshotPriceInvalidationServiceTest {

    @Test
    void doesNotClearANewerPriceChangeWhenAnOlderTargetedRunCompletes() {
        UUID ownerId = UUID.randomUUID();
        UUID portfolioId = UUID.randomUUID();
        UUID instrumentId = UUID.randomUUID();
        UUID runId = UUID.randomUUID();
        UUID oldPriceId = UUID.randomUUID();
        UUID newPriceId = UUID.randomUUID();
        var repository = mock(PortfolioSnapshotPriceInvalidationRepository.class);
        var jdbc = mock(JdbcTemplate.class);
        var invalidation = new PortfolioSnapshotPriceInvalidation(ownerId, portfolioId, instrumentId,
                LocalDate.of(2026, 1, 22), LocalDate.of(2026, 1, 21),
                newPriceId, "B3", "Newer price change");
        when(repository.findByOwnerIdAndPortfolioIdAndInstrumentId(ownerId, portfolioId, instrumentId))
                .thenReturn(Optional.of(invalidation));
        var service = new PortfolioSnapshotPriceInvalidationService(repository, jdbc);

        boolean completed = service.complete(ownerId, portfolioId, instrumentId, runId, oldPriceId);

        assertThat(completed).isFalse();
        assertThat(invalidation.getStatus()).isEqualTo("PENDING");
        assertThat(invalidation.getSourcePriceId()).isEqualTo(newPriceId);
    }

    @Test
    void completesOnlyTheExactPriceRevisionThatWasReprocessed() {
        UUID ownerId = UUID.randomUUID();
        UUID portfolioId = UUID.randomUUID();
        UUID instrumentId = UUID.randomUUID();
        UUID runId = UUID.randomUUID();
        UUID priceId = UUID.randomUUID();
        var repository = mock(PortfolioSnapshotPriceInvalidationRepository.class);
        var jdbc = mock(JdbcTemplate.class);
        var invalidation = new PortfolioSnapshotPriceInvalidation(ownerId, portfolioId, instrumentId,
                LocalDate.of(2026, 1, 22), LocalDate.of(2026, 1, 21),
                priceId, "PERSONAL", "Personal price change");
        when(repository.findByOwnerIdAndPortfolioIdAndInstrumentId(ownerId, portfolioId, instrumentId))
                .thenReturn(Optional.of(invalidation));
        var service = new PortfolioSnapshotPriceInvalidationService(repository, jdbc);

        boolean completed = service.complete(ownerId, portfolioId, instrumentId, runId, priceId);

        assertThat(completed).isTrue();
        assertThat(invalidation.getStatus()).isEqualTo("COMPLETED");
        assertThat(invalidation.getRecalculationRunId()).isEqualTo(runId);
        verify(repository).saveAndFlush(invalidation);
    }
}
