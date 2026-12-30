package com.bracco.ledgerflow.investment;

import jakarta.persistence.LockModeType;
import java.util.List;
import java.math.BigDecimal;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface InvestmentLotRepository extends JpaRepository<InvestmentLot, UUID> {
    @Query("""
            select count(distinct lot.owner.id)
            from InvestmentLot lot
            where lot.instrument.id = :instrumentId
              and lot.owner.id <> :userId
            """)
    long countDistinctOwnersOtherThanInstrument(
            @Param("instrumentId") UUID instrumentId, @Param("userId") UUID userId);

    @Query("""
            select distinct lot.instrument.id
            from InvestmentLot lot
            where lot.instrument.id in :instrumentIds
              and lot.owner.id <> :userId
            """)
    java.util.Set<UUID> findInstrumentIdsUsedByOtherOwners(
            @Param("instrumentIds") java.util.Collection<UUID> instrumentIds,
            @Param("userId") UUID userId);


    @Query("""
            select coalesce(sum(lot.quantityOriginal), 0)
            from InvestmentLot lot
            where lot.portfolio.id = :portfolioId
              and lot.instrument.id = :instrumentId
              and lot.origin = com.bracco.ledgerflow.investment.InvestmentLotOrigin.LEGACY_OPENING
              and lot.baselineLot is null
            """)
    BigDecimal sumLegacyOpeningQuantity(
            @Param("portfolioId") UUID portfolioId,
            @Param("instrumentId") UUID instrumentId);

    @Query("""
            select max(lot.createdAt)
            from InvestmentLot lot
            where lot.portfolio.id = :portfolioId
              and lot.instrument.id = :instrumentId
              and lot.origin = com.bracco.ledgerflow.investment.InvestmentLotOrigin.LEGACY_OPENING
              and lot.baselineLot is null
            """)
    java.time.Instant findLegacyOpeningBaselineAt(
            @Param("portfolioId") UUID portfolioId,
            @Param("instrumentId") UUID instrumentId);

    @Query("select count(lot) > 0 from InvestmentLot lot where lot.purchaseTransaction.id = :transactionId and lot.supersededAt is null")
    boolean existsActivePurchaseLot(@Param("transactionId") UUID transactionId);

    @Query("select count(lot) > 0 from InvestmentLot lot where lot.shortOpeningTransaction.id = :transactionId and lot.supersededAt is null")
    boolean existsActiveShortOpeningLot(@Param("transactionId") UUID transactionId);

    @Query("select lot from InvestmentLot lot where lot.shortOpeningTransaction.id = :transactionId and lot.supersededAt is null")
    java.util.Optional<InvestmentLot> findActiveByShortOpeningTransactionId(@Param("transactionId") UUID transactionId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select lot
            from InvestmentLot lot
            where lot.portfolio.id = :portfolioId
              and lot.instrument.id = :instrumentId
              and lot.supersededAt is null
            order by lot.acquisitionDate asc, lot.createdAt asc, lot.id asc
            """)
    List<InvestmentLot> findAllActiveForReprocessing(
            @Param("portfolioId") UUID portfolioId,
            @Param("instrumentId") UUID instrumentId);

    @Query("""
            select lot
            from InvestmentLot lot
            where lot.portfolio.id = :portfolioId
              and lot.instrument.id = :instrumentId
              and lot.origin = com.bracco.ledgerflow.investment.InvestmentLotOrigin.LEGACY_OPENING
              and lot.baselineLot is null
            order by lot.createdAt asc, lot.id asc
            """)
    List<InvestmentLot> findOriginalLegacyBaselineLots(
            @Param("portfolioId") UUID portfolioId,
            @Param("instrumentId") UUID instrumentId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select lot
            from InvestmentLot lot
            join fetch lot.instrument
            where lot.id = :lotId
              and lot.portfolio.id = :portfolioId
              and lot.owner.id = :ownerId
              and lot.supersededAt is null
            """)
    java.util.Optional<InvestmentLot> findByIdAndPortfolioIdAndOwnerIdForUpdate(
            @Param("lotId") UUID lotId,
            @Param("portfolioId") UUID portfolioId,
            @Param("ownerId") UUID ownerId);

    @Query("""
            select lot
            from InvestmentLot lot
            join fetch lot.instrument instrument
            where lot.portfolio.id = :portfolioId
              and lot.owner.id = :ownerId
              and lot.supersededAt is null
            order by lot.acquisitionDate asc, lot.createdAt asc, lot.id asc
            """)
    List<InvestmentLot> findAllByPortfolioIdAndOwnerId(
            @Param("portfolioId") UUID portfolioId,
            @Param("ownerId") UUID ownerId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select lot
            from InvestmentLot lot
            where lot.portfolio.id = :portfolioId
              and lot.instrument.id = :instrumentId
              and lot.quantityRemaining > 0
              and lot.supersededAt is null
              and lot.origin <> com.bracco.ledgerflow.investment.InvestmentLotOrigin.SHORT_OPENING
            order by lot.acquisitionDate asc, lot.createdAt asc, lot.id asc
            """)
    List<InvestmentLot> findOpenLotsForUpdate(
            @Param("portfolioId") UUID portfolioId,
            @Param("instrumentId") UUID instrumentId);
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select lot
            from InvestmentLot lot
            where lot.portfolio.id = :portfolioId
              and lot.instrument.id = :instrumentId
              and lot.origin = com.bracco.ledgerflow.investment.InvestmentLotOrigin.SHORT_OPENING
              and lot.quantityRemaining > 0
              and lot.supersededAt is null
            order by lot.acquisitionDate asc, lot.createdAt asc, lot.id asc
            """)
    List<InvestmentLot> findOpenShortLotsForUpdate(
            @Param("portfolioId") UUID portfolioId,
            @Param("instrumentId") UUID instrumentId);
}
