package com.bracco.ledgerflow.lending;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface SecuritiesLendingContractRepository extends JpaRepository<SecuritiesLendingContract, UUID> {
    @EntityGraph(attributePaths = {"portfolio", "instrument", "settlementAccount", "settlementAccount.institution"})
    List<SecuritiesLendingContract> findAllByOwnerIdAndPortfolioIdOrderByStartDateDescCreatedAtDesc(
            UUID ownerId, UUID portfolioId);

    @Query("""
            select coalesce(sum(contract.quantity), 0)
            from SecuritiesLendingContract contract
            where contract.owner.id = :ownerId
              and contract.portfolio.id = :portfolioId
              and contract.instrument.id = :instrumentId
              and contract.direction = com.bracco.ledgerflow.lending.LendingDirection.LEND
              and contract.status = com.bracco.ledgerflow.lending.SecuritiesLendingStatus.OPEN
            """)
    java.math.BigDecimal sumOpenLentQuantity(
            @Param("ownerId") UUID ownerId,
            @Param("portfolioId") UUID portfolioId,
            @Param("instrumentId") UUID instrumentId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @EntityGraph(attributePaths = {"portfolio", "instrument", "settlementAccount", "settlementAccount.institution"})
    @Query("""
            select contract from SecuritiesLendingContract contract
            where contract.id = :id and contract.owner.id = :ownerId
            """)
    Optional<SecuritiesLendingContract> findByIdAndOwnerIdForUpdate(
            @Param("id") UUID id, @Param("ownerId") UUID ownerId);
}
