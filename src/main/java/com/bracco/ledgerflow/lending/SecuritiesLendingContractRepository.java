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

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @EntityGraph(attributePaths = {"portfolio", "instrument", "settlementAccount", "settlementAccount.institution"})
    @Query("""
            select contract from SecuritiesLendingContract contract
            where contract.id = :id and contract.owner.id = :ownerId
            """)
    Optional<SecuritiesLendingContract> findByIdAndOwnerIdForUpdate(
            @Param("id") UUID id, @Param("ownerId") UUID ownerId);
}
