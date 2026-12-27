package com.bracco.ledgerflow.investment;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface InvestmentLotAllocationRepository extends JpaRepository<InvestmentLotAllocation, UUID> {
    boolean existsByInvestmentTransactionId(UUID transactionId);

    @Query("""
            select coalesce(sum(allocation.allocatedCostBasis), 0)
            from InvestmentLotAllocation allocation
            where allocation.investmentTransaction.id = :transactionId
            """)
    BigDecimal sumAllocatedCostBasis(@Param("transactionId") UUID transactionId);
}
