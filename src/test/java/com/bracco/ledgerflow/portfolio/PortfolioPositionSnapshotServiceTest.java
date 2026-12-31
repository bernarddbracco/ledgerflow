package com.bracco.ledgerflow.portfolio;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class PortfolioPositionSnapshotServiceTest {

    @Mock private PortfolioRepository portfolioRepository;
    @Mock private PortfolioPositionSnapshotRepository snapshotRepository;
    @Mock private PortfolioPositionSnapshotVersionRepository versionRepository;
    @Mock private PortfolioSnapshotRecalculationRunRepository runRepository;

    @InjectMocks private PortfolioPositionSnapshotService service;

    private UUID ownerId;
    private UUID portfolioId;
    private UUID instrumentId;
    private PortfolioSnapshotRecalculationRun run;

    @BeforeEach
    void setUp() {
        ownerId = UUID.randomUUID();
        portfolioId = UUID.randomUUID();
        instrumentId = UUID.randomUUID();
        run = new PortfolioSnapshotRecalculationRun(
                ownerId, portfolioId, LocalDate.of(2026, 12, 30), LocalDate.of(2026, 12, 30),
                "Initial daily snapshot", PortfolioSnapshotTriggerType.SCHEDULED,
                null, 1, "daily-2026-12-30", Map.of("sourceRevision", 1));
        run.start();
    }

    @Test
    void shouldPublishOriginalVersionAndCurrentProjectionInOrder() {
        PortfolioPositionSnapshotVersion version = version(
                PortfolioPositionSnapshotType.ORIGINAL, 1, null, "a".repeat(64));

        when(portfolioRepository.findByIdAndOwnerIdForUpdate(portfolioId, ownerId))
                .thenReturn(Optional.of(mock(Portfolio.class)));
        when(runRepository.findByIdAndOwnerIdForUpdate(run.getId(), ownerId)).thenReturn(Optional.of(run));
        when(snapshotRepository.findByPortfolioIdAndInstrumentIdAndReferenceDate(
                portfolioId, instrumentId, version.getReferenceDate())).thenReturn(Optional.empty());
        when(versionRepository.findTopByPortfolioIdAndInstrumentIdAndReferenceDateOrderByVersionNumberDesc(
                portfolioId, instrumentId, version.getReferenceDate())).thenReturn(Optional.empty());
        when(versionRepository.saveAndFlush(version)).thenReturn(version);
        when(snapshotRepository.saveAndFlush(any(PortfolioPositionSnapshot.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        PortfolioPositionSnapshot published = service.publishVersion(ownerId, version);

        assertEquals(version.getId(), published.getCurrentVersionId());
        assertEquals(PortfolioSnapshotQualityStatus.COMPLETE, published.getQualityStatus());
        assertEquals(version.getReferenceDate(), published.getReferenceDate());
        assertNotNull(published.getCalculatedAt());

        InOrder order = inOrder(versionRepository, snapshotRepository);
        order.verify(versionRepository).saveAndFlush(version);
        order.verify(snapshotRepository).saveAndFlush(any(PortfolioPositionSnapshot.class));
        verify(portfolioRepository).findByIdAndOwnerIdForUpdate(portfolioId, ownerId);
    }

    private PortfolioPositionSnapshotVersion version(
            PortfolioPositionSnapshotType type,
            int versionNumber,
            UUID supersedesVersionId,
            String fingerprint) {
        return new PortfolioPositionSnapshotVersion(
                portfolioId, instrumentId, LocalDate.of(2026, 12, 30), versionNumber, type,
                new BigDecimal("10.00000000"), new BigDecimal("12.00000000"),
                new BigDecimal("120.00000000"), new BigDecimal("13.00000000"),
                new BigDecimal("130.00000000"), BigDecimal.ZERO.setScale(8),
                new BigDecimal("10.00000000"), BigDecimal.ZERO.setScale(8),
                BigDecimal.ZERO.setScale(8), BigDecimal.ZERO.setScale(8), "BRL", 1,
                run.getId(), Instant.parse("2026-12-30T23:00:00Z"), supersedesVersionId,
                Map.of("transactions", java.util.List.of()), fingerprint,
                PortfolioSnapshotQualityStatus.COMPLETE, null, null, null, null, null, null,
                null, null, null, null, null, null, null);
    }
}
