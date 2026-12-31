package com.bracco.ledgerflow.portfolio;

import java.sql.Date;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Marks only owner/portfolio/instrument histories whose published dates can use a changed quote. */
@Service
public class PortfolioSnapshotPriceInvalidationService {
    private final PortfolioSnapshotPriceInvalidationRepository invalidations;

    public PortfolioSnapshotPriceInvalidationService(
            PortfolioSnapshotPriceInvalidationRepository invalidations) {
        this.invalidations = invalidations;
    }

    @Transactional
    public int markPriceChanged(UUID instrumentId, LocalDate effectiveDate, UUID sourcePriceId,
            String source, String reason, UUID ownerScope) {
        if (instrumentId == null || effectiveDate == null || source == null || source.isBlank()
                || reason == null || reason.isBlank()) {
            throw new IllegalArgumentException("Historical price change details are required");
        }
        List<Object[]> affected = invalidations.findAffectedPortfolioScopes(
                instrumentId, effectiveDate, ownerScope);
        int marked = 0;
        for (Object[] row : affected) {
            UUID ownerId = (UUID) row[0];
            UUID portfolioId = (UUID) row[1];
            LocalDate firstAffectedDate = row[2] instanceof Date date
                    ? date.toLocalDate() : (LocalDate) row[2];
            var existing = invalidations.findByOwnerIdAndPortfolioIdAndInstrumentId(
                    ownerId, portfolioId, instrumentId);
            if (existing.isPresent()) {
                existing.get().mergeChange(firstAffectedDate, effectiveDate, sourcePriceId, source, reason);
                invalidations.save(existing.get());
            } else {
                invalidations.save(new PortfolioSnapshotPriceInvalidation(ownerId, portfolioId,
                        instrumentId, firstAffectedDate, effectiveDate, sourcePriceId, source, reason));
            }
            marked++;
        }
        return marked;
    }

    @Transactional(readOnly = true)
    public List<PortfolioSnapshotPriceInvalidation> pending(UUID ownerId, UUID portfolioId) {
        if (ownerId == null || portfolioId == null) {
            throw new IllegalArgumentException("Owner and portfolio are required");
        }
        return invalidations.findAllByOwnerIdAndPortfolioIdAndStatusOrderByEarliestReferenceDateAsc(
                ownerId, portfolioId, "PENDING");
    }

    @Transactional
    public void complete(UUID ownerId, UUID portfolioId, UUID instrumentId, UUID runId) {
        PortfolioSnapshotPriceInvalidation invalidation = invalidations
                .findByOwnerIdAndPortfolioIdAndInstrumentId(ownerId, portfolioId, instrumentId)
                .orElseThrow(() -> new IllegalArgumentException("Pending price recalculation was not found"));
        invalidation.complete(runId);
        invalidations.saveAndFlush(invalidation);
    }
}
