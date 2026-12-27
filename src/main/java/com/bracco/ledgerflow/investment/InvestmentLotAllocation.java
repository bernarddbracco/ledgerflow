package com.bracco.ledgerflow.investment;

import com.github.f4b6a3.uuid.UuidCreator;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "investment_lot_allocations", uniqueConstraints = @UniqueConstraint(
        name = "uk_investment_lot_allocation_transaction_lot",
        columnNames = {"investment_transaction_id", "investment_lot_id"}))
public class InvestmentLotAllocation {
    @Id
    @Column(nullable = false, updatable = false)
    private UUID id = UuidCreator.getTimeOrderedEpoch();

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "investment_transaction_id", nullable = false, updatable = false)
    private InvestmentTransaction investmentTransaction;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "investment_lot_id", nullable = false, updatable = false)
    private InvestmentLot investmentLot;

    @Enumerated(EnumType.STRING)
    @Column(name = "allocation_method", nullable = false, length = 20, updatable = false)
    private LotAllocationMethod allocationMethod;

    @Column(nullable = false, precision = 24, scale = 8, updatable = false)
    private BigDecimal quantity;

    @Column(name = "allocated_cost_basis", nullable = false, precision = 24, scale = 8, updatable = false)
    private BigDecimal allocatedCostBasis;

    @Column(name = "calculation_revision", nullable = false, updatable = false)
    private int calculationRevision = 1;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected InvestmentLotAllocation() {
    }

    public InvestmentLotAllocation(InvestmentTransaction transaction, InvestmentLot lot,
            LotAllocationMethod method, BigDecimal quantity, BigDecimal costBasis) {
        this(transaction, lot, method, quantity, costBasis, 1);
    }

    public InvestmentLotAllocation(InvestmentTransaction transaction, InvestmentLot lot,
            LotAllocationMethod method, BigDecimal quantity, BigDecimal costBasis, int calculationRevision) {
        this.investmentTransaction = transaction;
        this.investmentLot = lot;
        this.allocationMethod = method;
        this.quantity = quantity;
        this.allocatedCostBasis = costBasis;
        this.calculationRevision = calculationRevision;
    }

    @PrePersist
    protected void onCreate() {
        createdAt = Instant.now();
    }

    public BigDecimal getAllocatedCostBasis() { return allocatedCostBasis; }
    public BigDecimal getQuantity() { return quantity; }
    public LotAllocationMethod getAllocationMethod() { return allocationMethod; }
    public InvestmentLot getInvestmentLot() { return investmentLot; }
    public int getCalculationRevision() { return calculationRevision; }
}
