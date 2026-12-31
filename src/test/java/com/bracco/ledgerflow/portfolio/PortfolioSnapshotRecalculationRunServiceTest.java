package com.bracco.ledgerflow.portfolio;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class PortfolioSnapshotRecalculationRunServiceTest {

    @Mock private PortfolioRepository portfolioRepository;
    @Mock private PortfolioSnapshotRecalculationRunRepository runRepository;

    @InjectMocks private PortfolioSnapshotRecalculationRunService service;

    @Test
    void shouldReturnExistingRunForSameIdempotentRequest() {
        UUID ownerId = UUID.randomUUID();
        UUID portfolioId = UUID.randomUUID();
        UUID requestedBy = UUID.randomUUID();
        Map<String, Object> watermark = Map.of("transactionRevision", 4);
        PortfolioSnapshotRecalculationRun existing = new PortfolioSnapshotRecalculationRun(
                ownerId, portfolioId, LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 31),
                "Historical correction", PortfolioSnapshotTriggerType.TRANSACTION_CORRECTION,
                requestedBy, 2, "same-request", watermark);

        when(portfolioRepository.findByIdAndOwnerId(portfolioId, ownerId))
                .thenReturn(Optional.of(org.mockito.Mockito.mock(Portfolio.class)));
        when(runRepository.findByOwnerIdAndIdempotencyKey(ownerId, "same-request"))
                .thenReturn(Optional.of(existing));

        PortfolioSnapshotRecalculationRun result = service.create(
                ownerId, portfolioId, LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 31),
                "Historical correction", PortfolioSnapshotTriggerType.TRANSACTION_CORRECTION,
                requestedBy, 2, "same-request", watermark);

        assertEquals(existing, result);
        verify(runRepository, never()).saveAndFlush(org.mockito.ArgumentMatchers.any());
    }

    @Test
    void shouldRejectReusingIdempotencyKeyForDifferentRequest() {
        UUID ownerId = UUID.randomUUID();
        UUID portfolioId = UUID.randomUUID();
        PortfolioSnapshotRecalculationRun existing = new PortfolioSnapshotRecalculationRun(
                ownerId, portfolioId, LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 31),
                "Historical correction", PortfolioSnapshotTriggerType.TRANSACTION_CORRECTION,
                null, 1, "same-request", Map.of());

        when(runRepository.findByOwnerIdAndIdempotencyKey(ownerId, "same-request"))
                .thenReturn(Optional.of(existing));

        assertThrows(IllegalStateException.class, () -> service.create(
                ownerId, null, LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 31),
                "Different reason", PortfolioSnapshotTriggerType.TRANSACTION_CORRECTION,
                null, 1, "same-request", Map.of()));
    }

    @Test
    void shouldRequirePortfolioOwnershipWhenCreatingPortfolioScopedRun() {
        UUID ownerId = UUID.randomUUID();
        UUID portfolioId = UUID.randomUUID();

        when(portfolioRepository.findByIdAndOwnerId(portfolioId, ownerId))
                .thenReturn(Optional.empty());

        assertThrows(PortfolioNotFoundException.class, () -> service.create(
                ownerId, portfolioId, LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 31),
                "Historical correction", PortfolioSnapshotTriggerType.TRANSACTION_CORRECTION,
                ownerId, 1, null, Map.of()));
    }
}
