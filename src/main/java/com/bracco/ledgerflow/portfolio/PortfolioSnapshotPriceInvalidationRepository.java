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
            SELECT p.owner_id, s.portfolio_id, MIN(s.reference_date)
            FROM public.portfolio_position_snapshots s
            JOIN public.portfolios p ON p.id = s.portfolio_id
            LEFT JOIN public.portfolio_position_snapshot_versions v ON v.id = s.current_version_id
            WHERE s.instrument_id = :instrumentId
              AND s.reference_date >= :effectiveDate
              AND (:ownerId IS NULL OR p.owner_id = :ownerId)
              AND (:priceSource = 'PERSONAL' OR COALESCE(v.price_source, '') <> 'PERSONAL')
            GROUP BY p.owner_id, s.portfolio_id
            ORDER BY p.owner_id, s.portfolio_id
            """, nativeQuery = true)
    List<Object[]> findAffectedPortfolioScopes(
            @Param("instrumentId") UUID instrumentId,
            @Param("effectiveDate") java.time.LocalDate effectiveDate,
            @Param("ownerId") UUID ownerId,
            @Param("priceSource") String priceSource);
}
