package com.bracco.ledgerflow.portfolio;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PortfolioSnapshotPriceInvalidationRepository
        extends JpaRepository<PortfolioSnapshotPriceInvalidation, UUID> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<PortfolioSnapshotPriceInvalidation> findByOwnerIdAndPortfolioIdAndInstrumentId(
            UUID ownerId, UUID portfolioId, UUID instrumentId);

    List<PortfolioSnapshotPriceInvalidation> findAllByOwnerIdAndPortfolioIdAndStatusOrderByEarliestReferenceDateAsc(
            UUID ownerId, UUID portfolioId, String status);

    @Query(value = """
            WITH affected_snapshots AS (
                SELECT p.owner_id, s.portfolio_id, s.instrument_id, s.reference_date, v.price_source
                FROM public.portfolio_position_snapshots s
                JOIN public.portfolios p ON p.id = s.portfolio_id
                LEFT JOIN public.portfolio_position_snapshot_versions v ON v.id = s.current_version_id
                UNION ALL
                SELECT p.owner_id, st.portfolio_id, st.instrument_id, st.reference_date,
                       st.snapshot_data ->> 'priceSource' AS price_source
                FROM public.portfolio_position_snapshot_staging st
                JOIN public.portfolios p ON p.id = st.portfolio_id
                UNION ALL
                SELECT p.owner_id, r.portfolio_id, :instrumentId,
                       GREATEST(r.reference_date_from, :effectiveDate), NULL::varchar
                FROM public.portfolio_snapshot_recalculation_runs r
                JOIN public.portfolios p ON p.id = r.portfolio_id
                WHERE r.status = 'RUNNING'
                  AND r.reference_date_to >= :effectiveDate
                  AND (:ownerId IS NULL OR p.owner_id = :ownerId)
            )
            SELECT owner_id, portfolio_id, MIN(reference_date)
            FROM affected_snapshots
            WHERE instrument_id = :instrumentId
              AND reference_date >= :effectiveDate
              AND (:ownerId IS NULL OR owner_id = :ownerId)
              AND (:priceSource = 'PERSONAL' OR COALESCE(price_source, '') <> 'PERSONAL')
            GROUP BY owner_id, portfolio_id
            ORDER BY owner_id, portfolio_id
            """, nativeQuery = true)
    List<Object[]> findAffectedPortfolioScopes(
            @Param("instrumentId") UUID instrumentId,
            @Param("effectiveDate") java.time.LocalDate effectiveDate,
            @Param("ownerId") UUID ownerId,
            @Param("priceSource") String priceSource);
}
