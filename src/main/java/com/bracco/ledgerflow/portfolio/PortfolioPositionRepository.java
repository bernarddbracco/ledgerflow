package com.bracco.ledgerflow.portfolio;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PortfolioPositionRepository extends JpaRepository<PortfolioPosition, UUID> {

    @Query("select count(p) from PortfolioPosition p where p.instrument.id = :instrumentId and p.quantity <> 0")
    long countOpenPositions(@Param("instrumentId") UUID instrumentId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select position
            from PortfolioPosition position
            where position.portfolio.id = :portfolioId
              and position.instrument.id = :instrumentId
            """)
    Optional<PortfolioPosition> findByPortfolioIdAndInstrumentIdForUpdate(
            @Param("portfolioId") UUID portfolioId,
            @Param("instrumentId") UUID instrumentId
    );

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select position
            from PortfolioPosition position
            where position.instrument.id = :instrumentId
            order by position.portfolio.id
            """)
    List<PortfolioPosition> findAllByInstrumentIdForUpdate(@Param("instrumentId") UUID instrumentId);

    @Query("""
            select count(distinct position.portfolio.owner.id)
            from PortfolioPosition position
            where position.instrument.id = :instrumentId
              and position.portfolio.owner.id <> :userId
            """)
    long countDistinctOwnersOtherThan(
            @Param("instrumentId") UUID instrumentId,
            @Param("userId") UUID userId
    );

    @Query("""
            select distinct position.instrument.id
            from PortfolioPosition position
            where position.instrument.id in :instrumentIds
              and position.portfolio.owner.id <> :userId
            """)
    java.util.Set<UUID> findInstrumentIdsUsedByOtherOwners(
            @Param("instrumentIds") java.util.Collection<UUID> instrumentIds,
            @Param("userId") UUID userId
    );

    @Query("""
            select position
            from PortfolioPosition position
            join fetch position.instrument instrument
            where position.portfolio.id = :portfolioId
              and position.portfolio.owner.id = :ownerId
            order by instrument.name asc
            """)
    List<PortfolioPosition> findAllByPortfolioAndOwner(
            @Param("portfolioId") UUID portfolioId,
            @Param("ownerId") UUID ownerId
    );
}
