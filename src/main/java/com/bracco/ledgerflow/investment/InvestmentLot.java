package com.bracco.ledgerflow.investment;

import com.bracco.ledgerflow.instrument.InvestmentInstrument;
import com.bracco.ledgerflow.portfolio.Portfolio;
import com.bracco.ledgerflow.user.User;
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
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

@Entity
@Table(name = "investment_lots")
public class InvestmentLot {
    private static final int SCALE = 8;

    @Id
    @Column(nullable = false, updatable = false)
    private UUID id = UuidCreator.getTimeOrderedEpoch();

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "owner_id", nullable = false, updatable = false)
    private User owner;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "portfolio_id", nullable = false, updatable = false)
    private Portfolio portfolio;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "instrument_id", nullable = false, updatable = false)
    private InvestmentInstrument instrument;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "purchase_transaction_id", updatable = false)
    private InvestmentTransaction purchaseTransaction;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "short_opening_transaction_id", updatable = false)
    private InvestmentTransaction shortOpeningTransaction;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 24)
    private InvestmentLotOrigin origin;

    @Column(name = "calculation_revision", nullable = false)
    private int calculationRevision = 1;

    @Column(name = "superseded_at")
    private Instant supersededAt;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "parent_lot_id", updatable = false)
    private InvestmentLot parentLot;

    @Column(name = "corporate_action_event_id", updatable = false)
    private UUID corporateActionEventId;

    @Column(name = "bond_payment_event_id", updatable = false)
    private UUID bondPaymentEventId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "baseline_lot_id", updatable = false)
    private InvestmentLot baselineLot;

    @Column(name = "acquisition_date", nullable = false)
    private LocalDate acquisitionDate;

    @Column(name = "quantity_original", nullable = false, precision = 24, scale = 8)
    private BigDecimal quantityOriginal;

    @Column(name = "quantity_remaining", nullable = false, precision = 24, scale = 8)
    private BigDecimal quantityRemaining;

    @Column(name = "original_cost_basis", nullable = false, precision = 24, scale = 8)
    private BigDecimal originalCostBasis;

    @Column(name = "remaining_cost_basis", nullable = false, precision = 24, scale = 8)
    private BigDecimal remainingCostBasis;

    @Column(name = "acquisition_unit_price", precision = 24, scale = 8)
    private BigDecimal acquisitionUnitPrice;

    @Column(length = 30)
    private String indexer;

    @Column(name = "contracted_rate", precision = 18, scale = 10)
    private BigDecimal contractedRate;

    @Enumerated(EnumType.STRING)
    @Column(name = "contracted_rate_unit", length = 40)
    private ContractedRateUnit contractedRateUnit;

    @Column(name = "issue_date")
    private LocalDate issueDate;

    @Column(name = "accrual_start_date")
    private LocalDate accrualStartDate;

    @Column(name = "maturity_date")
    private LocalDate maturityDate;

    @Column(name = "coupon_payments_per_year")
    private Integer couponPaymentsPerYear;

    @Column(name = "pre_fixed_rate_percent", precision = 18, scale = 10)
    private BigDecimal preFixedRatePercent;

    @Column(name = "yield_day_basis", length = 20)
    private String yieldDayBasis;

    @Column(name = "yield_rate_convention", length = 20)
    private String yieldRateConvention;

    @Column(name = "day_count_convention", length = 30)
    private String dayCountConvention;

    @Column(name = "amortization_type", length = 30)
    private String amortizationType;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected InvestmentLot() {
    }

    public InvestmentLot(InvestmentTransaction transaction) {
        this(transaction, transaction.getQuantity(), transaction.getNetAmount());
    }

    public InvestmentLot(InvestmentTransaction transaction, BigDecimal quantity, BigDecimal costBasis) {
        this(transaction, quantity, costBasis, 1);
    }

    public InvestmentLot(
            InvestmentTransaction transaction, BigDecimal quantity, BigDecimal costBasis, int calculationRevision) {
        if (transaction == null || transaction.getSide() != InvestmentTransactionSide.BUY) {
            throw new IllegalArgumentException("A purchase transaction is required to create an investment lot");
        }
        this.owner = transaction.getOwner();
        this.portfolio = transaction.getPortfolio();
        this.instrument = transaction.getInstrument();
        this.purchaseTransaction = transaction;
        this.origin = InvestmentLotOrigin.PURCHASE;
        this.calculationRevision = calculationRevision;
        this.acquisitionDate = transaction.getTradeDate();
        this.quantityOriginal = quantity.setScale(SCALE, RoundingMode.UNNECESSARY);
        this.quantityRemaining = this.quantityOriginal;
        this.originalCostBasis = costBasis.setScale(SCALE, RoundingMode.UNNECESSARY);
        this.remainingCostBasis = this.originalCostBasis;
        this.acquisitionUnitPrice = transaction.getUnitPrice().setScale(SCALE, RoundingMode.UNNECESSARY);
    }

    public static InvestmentLot shortOpening(
            InvestmentTransaction transaction, BigDecimal quantity, BigDecimal proceeds) {
        return shortOpening(transaction, quantity, proceeds, 1);
    }

    public static InvestmentLot shortOpening(
            InvestmentTransaction transaction, BigDecimal quantity, BigDecimal proceeds, int calculationRevision) {
        if (transaction == null || transaction.getSide() != InvestmentTransactionSide.SELL
                || quantity == null || quantity.signum() <= 0
                || proceeds == null || proceeds.signum() < 0) {
            throw new IllegalArgumentException("A valid short sale is required to create a short opening lot");
        }
        InvestmentLot lot = new InvestmentLot();
        lot.owner = transaction.getOwner();
        lot.portfolio = transaction.getPortfolio();
        lot.instrument = transaction.getInstrument();
        lot.shortOpeningTransaction = transaction;
        lot.origin = InvestmentLotOrigin.SHORT_OPENING;
        lot.calculationRevision = calculationRevision;
        lot.acquisitionDate = transaction.getTradeDate();
        lot.quantityOriginal = quantity.setScale(SCALE, RoundingMode.UNNECESSARY);
        lot.quantityRemaining = lot.quantityOriginal;
        lot.originalCostBasis = proceeds.setScale(SCALE, RoundingMode.UNNECESSARY);
        lot.remainingCostBasis = lot.originalCostBasis;
        lot.acquisitionUnitPrice = transaction.getUnitPrice().setScale(SCALE, RoundingMode.UNNECESSARY);
        return lot;
    }

    public InvestmentLot copyLegacyBaseline(int revision) {
        if (origin != InvestmentLotOrigin.LEGACY_OPENING || baselineLot != null) {
            throw new IllegalStateException("Only an original legacy opening lot can be copied as a baseline");
        }
        InvestmentLot copy = new InvestmentLot();
        copy.owner = owner;
        copy.portfolio = portfolio;
        copy.instrument = instrument;
        copy.origin = InvestmentLotOrigin.LEGACY_OPENING;
        copy.acquisitionDate = acquisitionDate;
        copy.quantityOriginal = quantityOriginal;
        copy.quantityRemaining = quantityOriginal;
        copy.originalCostBasis = originalCostBasis;
        copy.remainingCostBasis = originalCostBasis;
        copy.acquisitionUnitPrice = acquisitionUnitPrice;
        copy.indexer = indexer;
        copy.contractedRate = contractedRate;
        copy.contractedRateUnit = contractedRateUnit;
        copy.issueDate = issueDate;
        copy.accrualStartDate = accrualStartDate;
        copy.maturityDate = maturityDate;
        copy.couponPaymentsPerYear = couponPaymentsPerYear;
        copy.preFixedRatePercent = preFixedRatePercent;
        copy.yieldDayBasis = yieldDayBasis;
        copy.yieldRateConvention = yieldRateConvention;
        copy.dayCountConvention = dayCountConvention;
        copy.amortizationType = amortizationType;
        copy.calculationRevision = revision;
        copy.baselineLot = this;
        return copy;
    }

    public void supersede(Instant at) {
        if (supersededAt == null) {
            supersededAt = at == null ? Instant.now() : at;
        }
    }

    public InvestmentLot copyAfterCorporateAction(
            UUID eventId, BigDecimal newQuantity, BigDecimal newRemainingCostBasis) {
        if (eventId == null || origin == InvestmentLotOrigin.SHORT_OPENING
                || newQuantity == null || newQuantity.signum() <= 0
                || newRemainingCostBasis == null || newRemainingCostBasis.signum() < 0) {
            throw new IllegalArgumentException("A valid long lot corporate action adjustment is required");
        }
        InvestmentLot copy = new InvestmentLot();
        copy.owner = owner;
        copy.portfolio = portfolio;
        copy.instrument = instrument;
        copy.purchaseTransaction = null;
        copy.shortOpeningTransaction = null;
        copy.origin = InvestmentLotOrigin.CORPORATE_ACTION;
        copy.calculationRevision = calculationRevision;
        copy.parentLot = this;
        copy.corporateActionEventId = eventId;
        copy.acquisitionDate = acquisitionDate;
        copy.quantityOriginal = newQuantity.setScale(SCALE, RoundingMode.UNNECESSARY);
        copy.quantityRemaining = copy.quantityOriginal;
        copy.originalCostBasis = newRemainingCostBasis.setScale(SCALE, RoundingMode.UNNECESSARY);
        copy.remainingCostBasis = copy.originalCostBasis;
        copy.acquisitionUnitPrice = copy.quantityOriginal.signum() == 0
                ? BigDecimal.ZERO.setScale(SCALE)
                : copy.remainingCostBasis.divide(copy.quantityOriginal, SCALE, RoundingMode.HALF_UP);
        copy.indexer = indexer;
        copy.contractedRate = contractedRate;
        copy.contractedRateUnit = contractedRateUnit;
        copy.issueDate = issueDate;
        copy.accrualStartDate = accrualStartDate;
        copy.maturityDate = maturityDate;
        copy.couponPaymentsPerYear = couponPaymentsPerYear;
        copy.preFixedRatePercent = preFixedRatePercent;
        copy.yieldDayBasis = yieldDayBasis;
        copy.yieldRateConvention = yieldRateConvention;
        copy.dayCountConvention = dayCountConvention;
        copy.amortizationType = amortizationType;
        return copy;
    }


    public InvestmentLot copyAfterBondPayment(
            UUID eventId, BigDecimal newQuantityRemaining, BigDecimal newRemainingCostBasis) {
        if (eventId == null || origin == InvestmentLotOrigin.SHORT_OPENING || supersededAt != null
                || newQuantityRemaining == null || newQuantityRemaining.signum() < 0
                || newQuantityRemaining.compareTo(quantityRemaining) > 0
                || newRemainingCostBasis == null || newRemainingCostBasis.signum() < 0
                || newRemainingCostBasis.compareTo(remainingCostBasis) > 0) {
            throw new IllegalArgumentException("A valid bond payment lot adjustment is required");
        }
        InvestmentLot copy = new InvestmentLot();
        copy.owner = owner;
        copy.portfolio = portfolio;
        copy.instrument = instrument;
        copy.purchaseTransaction = null;
        copy.shortOpeningTransaction = null;
        copy.origin = InvestmentLotOrigin.BOND_PAYMENT;
        copy.calculationRevision = calculationRevision;
        copy.parentLot = this;
        copy.bondPaymentEventId = eventId;
        copy.acquisitionDate = acquisitionDate;
        copy.quantityOriginal = quantityRemaining.setScale(SCALE, RoundingMode.UNNECESSARY);
        copy.quantityRemaining = newQuantityRemaining.setScale(SCALE, RoundingMode.UNNECESSARY);
        copy.originalCostBasis = remainingCostBasis.setScale(SCALE, RoundingMode.UNNECESSARY);
        copy.remainingCostBasis = newRemainingCostBasis.setScale(SCALE, RoundingMode.UNNECESSARY);
        copy.acquisitionUnitPrice = copy.quantityOriginal.signum() == 0
                ? BigDecimal.ZERO.setScale(SCALE)
                : copy.originalCostBasis.divide(copy.quantityOriginal, SCALE, RoundingMode.HALF_UP);
        copy.indexer = indexer;
        copy.contractedRate = contractedRate;
        copy.contractedRateUnit = contractedRateUnit;
        copy.issueDate = issueDate;
        copy.accrualStartDate = accrualStartDate;
        copy.maturityDate = maturityDate;
        copy.couponPaymentsPerYear = couponPaymentsPerYear;
        copy.preFixedRatePercent = preFixedRatePercent;
        copy.yieldDayBasis = yieldDayBasis;
        copy.yieldRateConvention = yieldRateConvention;
        copy.dayCountConvention = dayCountConvention;
        copy.amortizationType = amortizationType;
        return copy;
    }

    public BigDecimal allocate(BigDecimal requestedQuantity) {
        if (requestedQuantity == null || requestedQuantity.signum() <= 0
                || requestedQuantity.compareTo(quantityRemaining) > 0) {
            throw new IllegalArgumentException("Invalid investment lot allocation quantity");
        }
        BigDecimal allocatedCost;
        if (requestedQuantity.compareTo(quantityRemaining) == 0) {
            allocatedCost = remainingCostBasis;
        } else {
            allocatedCost = remainingCostBasis.multiply(requestedQuantity)
                    .divide(quantityRemaining, SCALE, RoundingMode.HALF_UP);
        }
        quantityRemaining = quantityRemaining.subtract(requestedQuantity).setScale(SCALE, RoundingMode.UNNECESSARY);
        remainingCostBasis = remainingCostBasis.subtract(allocatedCost).setScale(SCALE, RoundingMode.HALF_UP);
        if (remainingCostBasis.signum() < 0) {
            throw new IllegalStateException("Investment lot remaining cost basis cannot be negative");
        }
        return allocatedCost;
    }

    /**
     * Reduces this lot's remaining acquisition cost basis by a returned-principal amount.
     * Quantity is deliberately unchanged: fund amortization returns capital, it does not
     * redeem fund units. The event allocation must be persisted separately for audit.
     */
    public BigDecimal applyCapitalAmortization(BigDecimal requestedAmount) {
        if (requestedAmount == null || requestedAmount.signum() < 0) {
            throw new IllegalArgumentException("Capital amortization amount cannot be negative");
        }
        BigDecimal amount = requestedAmount.setScale(SCALE, RoundingMode.UNNECESSARY);
        if (amount.compareTo(remainingCostBasis) > 0) {
            throw new IllegalArgumentException("Capital amortization cannot exceed the lot's remaining cost basis");
        }
        remainingCostBasis = remainingCostBasis.subtract(amount).setScale(SCALE, RoundingMode.UNNECESSARY);
        return amount;
    }

    public void updateContractTerms(
            String indexer,
            BigDecimal contractedRate,
            String contractedRateUnit,
            LocalDate issueDate,
            LocalDate accrualStartDate,
            LocalDate maturityDate,
            Integer couponPaymentsPerYear,
            BigDecimal preFixedRatePercent,
            String yieldDayBasis,
            String yieldRateConvention,
            String dayCountConvention,
            String amortizationType) {
        this.indexer = indexer;
        this.contractedRate = contractedRate;
        this.contractedRateUnit = contractedRateUnit == null
                ? null : ContractedRateUnit.valueOf(contractedRateUnit);
        this.issueDate = issueDate;
        this.accrualStartDate = accrualStartDate;
        this.maturityDate = maturityDate;
        this.couponPaymentsPerYear = couponPaymentsPerYear;
        this.preFixedRatePercent = preFixedRatePercent;
        this.yieldDayBasis = yieldDayBasis;
        this.yieldRateConvention = yieldRateConvention;
        this.dayCountConvention = dayCountConvention;
        this.amortizationType = amortizationType;
    }

    @PrePersist
    protected void onCreate() {
        Instant now = Instant.now();
        createdAt = now;
        updatedAt = now;
    }

    @PreUpdate
    protected void onUpdate() {
        updatedAt = Instant.now();
    }

    public UUID getId() { return id; }
    public User getOwner() { return owner; }
    public Portfolio getPortfolio() { return portfolio; }
    public InvestmentInstrument getInstrument() { return instrument; }
    public InvestmentTransaction getPurchaseTransaction() { return purchaseTransaction; }
    public InvestmentTransaction getShortOpeningTransaction() { return shortOpeningTransaction; }
    public InvestmentLotOrigin getOrigin() { return origin; }
    public int getCalculationRevision() { return calculationRevision; }
    public Instant getSupersededAt() { return supersededAt; }
    public InvestmentLot getBaselineLot() { return baselineLot; }
    public InvestmentLot getParentLot() { return parentLot; }
    public UUID getCorporateActionEventId() { return corporateActionEventId; }
    public UUID getBondPaymentEventId() { return bondPaymentEventId; }
    public LocalDate getAcquisitionDate() { return acquisitionDate; }
    public BigDecimal getQuantityOriginal() { return quantityOriginal; }
    public BigDecimal getQuantityRemaining() { return quantityRemaining; }
    public BigDecimal getOriginalCostBasis() { return originalCostBasis; }
    public BigDecimal getRemainingCostBasis() { return remainingCostBasis; }
    public BigDecimal getAcquisitionUnitPrice() { return acquisitionUnitPrice; }
    public String getIndexer() { return indexer; }
    public BigDecimal getContractedRate() { return contractedRate; }
    public ContractedRateUnit getContractedRateUnit() { return contractedRateUnit; }
    public LocalDate getIssueDate() { return issueDate; }
    public LocalDate getAccrualStartDate() { return accrualStartDate; }
    public LocalDate getMaturityDate() { return maturityDate; }
    public Integer getCouponPaymentsPerYear() { return couponPaymentsPerYear; }
    public BigDecimal getPreFixedRatePercent() { return preFixedRatePercent; }
    public String getYieldDayBasis() { return yieldDayBasis; }
    public String getYieldRateConvention() { return yieldRateConvention; }
    public String getDayCountConvention() { return dayCountConvention; }
    public String getAmortizationType() { return amortizationType; }
}
