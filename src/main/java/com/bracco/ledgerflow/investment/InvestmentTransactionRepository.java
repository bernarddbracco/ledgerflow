package com.bracco.ledgerflow.investment;

import java.math.BigDecimal;
import java.util.Optional;
import java.util.List;
import java.time.Instant;
import java.util.UUID;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface InvestmentTransactionRepository extends JpaRepository<InvestmentTransaction, UUID> {

    boolean existsByInstrumentId(UUID instrumentId);
    @Query("""
            select count(distinct tx.owner.id)
            from InvestmentTransaction tx
            where tx.instrument.id = :instrumentId
              and tx.owner.id <> :userId
            """)
    long countDistinctOwnersOtherThanInstrument(
            @Param("instrumentId") UUID instrumentId, @Param("userId") UUID userId);

    @Query("""
            select distinct tx.instrument.id
            from InvestmentTransaction tx
            where tx.instrument.id in :instrumentIds
              and tx.owner.id <> :userId
            """)
    java.util.Set<UUID> findInstrumentIdsUsedByOtherOwners(
            @Param("instrumentIds") java.util.Collection<UUID> instrumentIds,
            @Param("userId") UUID userId);


    @Query("""
            select distinct t.portfolio.id from InvestmentTransaction t
            where t.instrument.id = :instrumentId and t.status = :status
            """)
    List<UUID> findPortfoliosForInstrument(@Param("instrumentId") UUID instrumentId,
            @Param("status") InvestmentTransactionStatus status);

    @EntityGraph(attributePaths = {"portfolio", "instrument", "settlementAccount", "settlementAccount.institution"})
    Optional<InvestmentTransaction> findByOwnerIdAndIdempotencyKey(UUID ownerId, String idempotencyKey);

    @EntityGraph(attributePaths = {"portfolio", "instrument", "settlementAccount", "settlementAccount.institution"})
    Optional<InvestmentTransaction> findByIdAndOwnerId(UUID id, UUID ownerId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @EntityGraph(attributePaths = {"portfolio", "instrument", "settlementAccount", "settlementAccount.institution"})
    @Query("""
            select transaction
            from InvestmentTransaction transaction
            where transaction.id = :id and transaction.owner.id = :ownerId
            """)
    Optional<InvestmentTransaction> findByIdAndOwnerIdForUpdate(
            @Param("id") UUID id,
            @Param("ownerId") UUID ownerId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @EntityGraph(attributePaths = {"portfolio", "instrument", "settlementAccount", "settlementAccount.institution"})
    List<InvestmentTransaction> findAllByPortfolioIdAndInstrumentIdAndStatusAndCreatedAtAfterOrderByTradeDateAscCreatedAtAscIdAsc(
            UUID portfolioId,
            UUID instrumentId,
            InvestmentTransactionStatus status,
            Instant createdAt);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @EntityGraph(attributePaths = {"portfolio", "instrument", "settlementAccount", "settlementAccount.institution"})
    List<InvestmentTransaction> findAllByPortfolioIdAndInstrumentIdAndStatusAndTradeDateGreaterThanOrderByTradeDateAscCreatedAtAscIdAsc(
            UUID portfolioId,
            UUID instrumentId,
            InvestmentTransactionStatus status,
            java.time.LocalDate tradeDate);


    @EntityGraph(attributePaths = {"portfolio", "instrument", "settlementAccount", "settlementAccount.institution"})
    Page<InvestmentTransaction> findAllByOwnerIdOrderByTradeDateDescCreatedAtDesc(
            UUID ownerId, Pageable pageable);

    @EntityGraph(attributePaths = {"portfolio", "instrument", "settlementAccount", "settlementAccount.institution"})
    Page<InvestmentTransaction> findAllByOwnerIdAndPortfolioIdOrderByTradeDateDescCreatedAtDesc(
            UUID ownerId, UUID portfolioId, Pageable pageable);

    @Query("""
            select coalesce(sum(
                case when investmentTransaction.side = :buySide
                     then investmentTransaction.quantity
                     else -investmentTransaction.quantity
                end
            ), 0)
            from InvestmentTransaction investmentTransaction
            where investmentTransaction.portfolio.id = :portfolioId
              and investmentTransaction.instrument.id = :instrumentId
              and investmentTransaction.status = :status
            """)
    BigDecimal calculateNetQuantity(
            @Param("portfolioId") UUID portfolioId,
            @Param("instrumentId") UUID instrumentId,
            @Param("status") InvestmentTransactionStatus status,
            @Param("buySide") InvestmentTransactionSide buySide
    );
    @Query("""
            select coalesce(sum(
                case when investmentTransaction.side = :buySide
                     then investmentTransaction.quantity
                     else -investmentTransaction.quantity
                end
            ), 0)
            from InvestmentTransaction investmentTransaction
            where investmentTransaction.portfolio.id = :portfolioId
              and investmentTransaction.instrument.id = :instrumentId
              and investmentTransaction.status = :status
              and investmentTransaction.createdAt > :after
            """)
    BigDecimal calculateNetQuantityAfter(
            @Param("portfolioId") UUID portfolioId,
            @Param("instrumentId") UUID instrumentId,
            @Param("status") InvestmentTransactionStatus status,
            @Param("buySide") InvestmentTransactionSide buySide,
            @Param("after") java.time.Instant after
    );

}
