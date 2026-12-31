package com.bracco.ledgerflow.portfolio;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class PortfolioSnapshotDomainTest {
    private final UUID portfolioId = UUID.randomUUID();
    private final UUID instrumentId = UUID.randomUUID();


    @Test
    void shouldRequireOriginalVersionForFirstPublishedSnapshot() {
        PortfolioPositionSnapshotVersion restated = version(
                PortfolioPositionSnapshotType.RESTATED, 2, UUID.randomUUID(), "b".repeat(64));

        assertThrows(IllegalStateException.class, () -> new PortfolioPositionSnapshot(restated));
    }

    @Test
    void shouldRequireRestatementToSupersedeCurrentVersion() {
        PortfolioPositionSnapshotVersion original = version(
                PortfolioPositionSnapshotType.ORIGINAL, 1, null, "a".repeat(64));
        PortfolioPositionSnapshot snapshot = new PortfolioPositionSnapshot(original);

        PortfolioPositionSnapshotVersion wrongLineage = version(
                PortfolioPositionSnapshotType.RESTATED, 2, UUID.randomUUID(), "b".repeat(64));
        assertThrows(IllegalStateException.class, () -> snapshot.publish(wrongLineage));

        PortfolioPositionSnapshotVersion restated = version(
                PortfolioPositionSnapshotType.RESTATED, 2, original.getId(), "c".repeat(64));
        snapshot.publish(restated);

        assertEquals(restated.getId(), snapshot.getCurrentVersionId());
        assertEquals(PortfolioSnapshotQualityStatus.COMPLETE, snapshot.getQualityStatus());
        assertEquals(new BigDecimal("12.00000000"), snapshot.getQuantity());
    }

    @Test
    void shouldTrackRecalculationRunLifecycle() {
        PortfolioSnapshotRecalculationRun run = new PortfolioSnapshotRecalculationRun(
                UUID.randomUUID(), UUID.randomUUID(), LocalDate.of(2026, 1, 1),
                LocalDate.of(2026, 1, 31), "Correction of a confirmed transaction",
                PortfolioSnapshotTriggerType.TRANSACTION_CORRECTION, UUID.randomUUID(),
                1, "snapshot-run-1", Map.of("transactionRevision", 2));

        run.start();
        run.updateProgress(4, 4);
        run.complete(4, 4);

        assertEquals(PortfolioSnapshotRecalculationStatus.COMPLETED, run.getStatus());
        assertEquals(4, run.getAffectedPositionsCount());
        assertEquals(4, run.getCreatedVersionsCount());
        assertNull(run.getErrorDetails());
        assertThrows(IllegalStateException.class, run::start);
    }

    @Test
    void shouldPreserveFailureDetailsOnRecalculationRun() {
        PortfolioSnapshotRecalculationRun run = new PortfolioSnapshotRecalculationRun(
                UUID.randomUUID(), null, LocalDate.of(2026, 1, 1),
                LocalDate.of(2026, 1, 31), "Scheduled daily close",
                PortfolioSnapshotTriggerType.SCHEDULED, null, 1, null, Map.of());

        run.start();
        run.fail("Required market price was unavailable");

        assertEquals(PortfolioSnapshotRecalculationStatus.FAILED, run.getStatus());
        assertEquals("Required market price was unavailable", run.getErrorDetails());
        assertThrows(IllegalStateException.class, () -> run.complete(0, 0));
    }

    private PortfolioPositionSnapshotVersion version(
            PortfolioPositionSnapshotType type, int versionNumber,
            UUID supersedesVersionId, String fingerprint) {
        return new PortfolioPositionSnapshotVersion(
                portfolioId,
                instrumentId,
                LocalDate.of(2026, 12, 30),
                versionNumber,
                type,
                new BigDecimal("12.00000000"),
                new BigDecimal("10.00000000"),
                new BigDecimal("120.00000000"),
                new BigDecimal("11.00000000"),
                new BigDecimal("132.00000000"),
                BigDecimal.ZERO.setScale(8),
                new BigDecimal("12.00000000"),
                BigDecimal.ZERO.setScale(8),
                BigDecimal.ZERO.setScale(8),
                BigDecimal.ZERO.setScale(8),
                "BRL",
                1,
                UUID.randomUUID(),
                Instant.parse("2026-12-30T23:00:00Z"),
                supersedesVersionId,
                Map.of("transactions", java.util.List.of()),
                fingerprint,
                PortfolioSnapshotQualityStatus.COMPLETE,
                null, null, null, null, null, null,
                null, null, null, null, null, null, null);
    }
}
