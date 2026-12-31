package com.bracco.ledgerflow.portfolio;

import java.sql.Date;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

/** Marks only owner/portfolio/instrument histories whose published dates can use a changed quote. */
@Service
public class PortfolioSnapshotPriceInvalidationService {
    private final PortfolioSnapshotPriceInvalidationRepository invalidations;
    private final JdbcTemplate jdbcTemplate;

    public PortfolioSnapshotPriceInvalidationService(
            PortfolioSnapshotPriceInvalidationRepository invalidations, JdbcTemplate jdbcTemplate) {
        this.invalidations = invalidations;
        this.jdbcTemplate = jdbcTemplate;
    }

    @Transactional
    public int markPriceChanged(UUID instrumentId, LocalDate effectiveDate, UUID sourcePriceId,
            String source, String reason, UUID ownerScope) {
        if (instrumentId == null || effectiveDate == null || source == null || source.isBlank()
                || reason == null || reason.isBlank()) {
            throw new IllegalArgumentException("Historical price change details are required");
        }
        List<Object[]> affected = invalidations.findAffectedPortfolioScopes(
                instrumentId, effectiveDate, ownerScope, source);
        int marked = 0;
        for (Object[] row : affected) {
            UUID ownerId = (UUID) row[0];
            UUID portfolioId = (UUID) row[1];
            LocalDate firstAffectedDate = row[2] instanceof Date date
                    ? date.toLocalDate() : (LocalDate) row[2];
            jdbcTemplate.update("""
                    INSERT INTO public.portfolio_snapshot_price_invalidations (
                        owner_id, portfolio_id, instrument_id, earliest_reference_date,
                        latest_price_reference_date, source_price_id, price_source, reason,
                        status, created_at, updated_at
                    ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, 'PENDING', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
                    ON CONFLICT (owner_id, portfolio_id, instrument_id) DO UPDATE SET
                        earliest_reference_date = LEAST(
                            portfolio_snapshot_price_invalidations.earliest_reference_date,
                            EXCLUDED.earliest_reference_date),
                        latest_price_reference_date = GREATEST(
                            portfolio_snapshot_price_invalidations.latest_price_reference_date,
                            EXCLUDED.latest_price_reference_date),
                        source_price_id = EXCLUDED.source_price_id,
                        price_source = EXCLUDED.price_source,
                        reason = EXCLUDED.reason,
                        status = 'PENDING',
                        recalculation_run_id = NULL,
                        updated_at = CURRENT_TIMESTAMP
                    """, ownerId, portfolioId, instrumentId, firstAffectedDate, effectiveDate,
                    sourcePriceId, source, reason);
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
    public boolean complete(UUID ownerId, UUID portfolioId, UUID instrumentId, UUID runId, UUID expectedPriceId) {
        PortfolioSnapshotPriceInvalidation invalidation = invalidations
                .findByOwnerIdAndPortfolioIdAndInstrumentId(ownerId, portfolioId, instrumentId)
                .orElseThrow(() -> new IllegalArgumentException("Pending price recalculation was not found"));
        if (!java.util.Objects.equals(invalidation.getSourcePriceId(), expectedPriceId)) {
            return false;
        }
        invalidation.complete(runId);
        invalidations.saveAndFlush(invalidation);
        return true;
    }
}
