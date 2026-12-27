package com.bracco.ledgerflow.investment;

import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface InvestmentTransactionRepository extends JpaRepository<InvestmentTransaction, UUID> {

    @EntityGraph(attributePaths = {"portfolio", "instrument"})
    Optional<InvestmentTransaction> findByOwnerIdAndIdempotencyKey(UUID ownerId, String idempotencyKey);

    @EntityGraph(attributePaths = {"portfolio", "instrument"})
    Optional<InvestmentTransaction> findByIdAndOwnerId(UUID id, UUID ownerId);

    @EntityGraph(attributePaths = {"portfolio", "instrument"})
    Page<InvestmentTransaction> findAllByOwnerIdOrderByTradeDateDescCreatedAtDesc(
            UUID ownerId, Pageable pageable);

    @EntityGraph(attributePaths = {"portfolio", "instrument"})
    Page<InvestmentTransaction> findAllByOwnerIdAndPortfolioIdOrderByTradeDateDescCreatedAtDesc(
            UUID ownerId, UUID portfolioId, Pageable pageable);

    @Query("""
            select coalesce(sum(
                case when transaction.side = :buySide
                     then transaction.quantity
                     else -transaction.quantity
                end
            ), 0)
            from InvestmentTransaction transaction
            where transaction.portfolio.id = :portfolioId
              and transaction.instrument.id = :instrumentId
              and transaction.status = :status
            """)
    BigDecimal calculateNetQuantity(
            @Param("portfolioId") UUID portfolioId,
            @Param("instrumentId") UUID instrumentId,
            @Param("status") InvestmentTransactionStatus status,
            @Param("buySide") InvestmentTransactionSide buySide
    );
}
