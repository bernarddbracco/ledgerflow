package com.bracco.ledgerflow.portfolio;

import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class PortfolioPositionSnapshotService {
    private final PortfolioRepository portfolioRepository;
    private final PortfolioPositionSnapshotRepository snapshotRepository;
    private final PortfolioPositionSnapshotVersionRepository versionRepository;
    private final PortfolioSnapshotRecalculationRunRepository runRepository;

    public PortfolioPositionSnapshotService(
            PortfolioRepository portfolioRepository,
            PortfolioPositionSnapshotRepository snapshotRepository,
            PortfolioPositionSnapshotVersionRepository versionRepository,
            PortfolioSnapshotRecalculationRunRepository runRepository) {
        this.portfolioRepository = portfolioRepository;
        this.snapshotRepository = snapshotRepository;
        this.versionRepository = versionRepository;
        this.runRepository = runRepository;
    }

    /**
     * Publishes an immutable version and its current projection atomically.
     * The portfolio row lock serializes snapshot publication for the owner-scoped portfolio.
     */
    @Transactional
    public PortfolioPositionSnapshot publishVersion(
            UUID ownerId, PortfolioPositionSnapshotVersion version) {
        if (ownerId == null || version == null) {
            throw new IllegalArgumentException("Snapshot owner and version are required");
        }

        portfolioRepository.findByIdAndOwnerIdForUpdate(version.getPortfolioId(), ownerId)
                .orElseThrow(() -> new PortfolioNotFoundException(version.getPortfolioId()));

        validateRecalculationRun(ownerId, version);

        var current = snapshotRepository.findByPortfolioIdAndInstrumentIdAndReferenceDate(
                version.getPortfolioId(), version.getInstrumentId(), version.getReferenceDate());
        var latestVersion = versionRepository
                .findTopByPortfolioIdAndInstrumentIdAndReferenceDateOrderByVersionNumberDesc(
                        version.getPortfolioId(), version.getInstrumentId(), version.getReferenceDate());

        if (latestVersion.isPresent()) {
            PortfolioPositionSnapshotVersion latest = latestVersion.get();
            if (latest.getSourceFingerprint().equals(version.getSourceFingerprint())) {
                if (current.isPresent() && latest.getId().equals(current.get().getCurrentVersionId())) {
                    return current.get();
                }
                throw new IllegalStateException(
                        "The latest immutable snapshot version is not the currently published version");
            }
            if (version.getSnapshotType() != PortfolioPositionSnapshotType.RESTATED
                    || !latest.getId().equals(version.getSupersedesVersionId())
                    || version.getVersionNumber() != latest.getVersionNumber() + 1) {
                throw new IllegalStateException(
                        "A restated snapshot must supersede the latest version and increment its version number");
            }
            if (current.isEmpty() || !latest.getId().equals(current.get().getCurrentVersionId())) {
                throw new IllegalStateException(
                        "The current snapshot projection does not match the latest immutable version");
            }
        } else {
            if (version.getSnapshotType() != PortfolioPositionSnapshotType.ORIGINAL
                    || version.getVersionNumber() != 1
                    || version.getSupersedesVersionId() != null) {
                throw new IllegalStateException(
                        "The first snapshot version must be ORIGINAL with version number 1");
            }
            if (current.isPresent() && current.get().getCurrentVersionId() != null) {
                throw new IllegalStateException(
                        "A current snapshot version exists without a matching immutable version record");
            }
        }

        versionRepository.saveAndFlush(version);
        PortfolioPositionSnapshot snapshot = current.orElseGet(PortfolioPositionSnapshot::new);
        snapshot.publish(version);
        return snapshotRepository.saveAndFlush(snapshot);
    }

    private void validateRecalculationRun(
            UUID ownerId, PortfolioPositionSnapshotVersion version) {
        if (version.getRecalculationRunId() == null) {
            throw new IllegalArgumentException("Every published snapshot version must reference a recalculation run");
        }
        PortfolioSnapshotRecalculationRun run = runRepository
                .findByIdAndOwnerIdForUpdate(version.getRecalculationRunId(), ownerId)
                .orElseThrow(() -> new IllegalArgumentException(
                        "Snapshot recalculation run does not belong to the requested owner"));
        if (run.getStatus() != PortfolioSnapshotRecalculationStatus.RUNNING
                || (run.getPortfolioId() != null && !run.getPortfolioId().equals(version.getPortfolioId()))
                || version.getReferenceDate().isBefore(run.getReferenceDateFrom())
                || version.getReferenceDate().isAfter(run.getReferenceDateTo())) {
            throw new IllegalStateException(
                    "Snapshot version does not belong to the active recalculation run scope");
        }
    }
}
