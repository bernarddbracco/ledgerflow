package com.bracco.ledgerflow.investment;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface InvestmentLotAllocationRepository extends JpaRepository<InvestmentLotAllocation, UUID> {
    @Query("""
            select count(allocation) > 0
            from InvestmentLotAllocation allocation
            where allocation.investmentTransaction.id = :transactionId
              and allocation.investmentLot.supersededAt is null
            """)
    boolean existsByInvestmentTransactionId(@Param("transactionId") UUID transactionId);

    @Query("""
            select coalesce(sum(allocation.allocatedCostBasis), 0)
            from InvestmentLotAllocation allocation
            where allocation.investmentTransaction.id = :transactionId
              and allocation.investmentLot.supersededAt is null
            """)
    BigDecimal sumAllocatedCostBasis(@Param("transactionId") UUID transactionId);

    @Query("""
            select coalesce(sum(allocation.quantity), 0)
            from InvestmentLotAllocation allocation
            where allocation.investmentTransaction.id = :transactionId
              and allocation.investmentLot.supersededAt is null
            """)
    BigDecimal sumAllocatedQuantity(@Param("transactionId") UUID transactionId);

}
