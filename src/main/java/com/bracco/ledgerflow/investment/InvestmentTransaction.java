package com.bracco.ledgerflow.investment;

import com.bracco.ledgerflow.instrument.InvestmentInstrument;
import com.bracco.ledgerflow.account.Account;
import com.bracco.ledgerflow.portfolio.Portfolio;
import com.bracco.ledgerflow.user.User;
import com.github.f4b6a3.uuid.UuidCreator;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

@Entity
@Table(
        name = "investment_transactions",
        uniqueConstraints = @UniqueConstraint(
                name = "uk_investment_transactions_owner_idempotency_key",
                columnNames = {"owner_id", "idempotency_key"}
        ),
        indexes = {
                @Index(name = "idx_investment_transactions_portfolio_instrument", columnList = "portfolio_id,instrument_id,trade_date")
        }
)
public class InvestmentTransaction {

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
    @JoinColumn(name = "account_id", updatable = false)
    private Account settlementAccount;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private InvestmentTransactionSide side;

    @Column(nullable = false, precision = 24, scale = 8)
    private BigDecimal quantity;

    @Column(name = "unit_price", nullable = false, precision = 24, scale = 8)
    private BigDecimal unitPrice;

    @Column(nullable = false, precision = 24, scale = 8)
    private BigDecimal fees;

    @Column(name = "gross_amount", nullable = false, precision = 24, scale = 8)
    private BigDecimal grossAmount;

    @Column(name = "net_amount", nullable = false, precision = 24, scale = 8)
    private BigDecimal netAmount;

    @Column(nullable = false, length = 3)
    private String currency;

    @Column(name = "trade_date", nullable = false)
    private LocalDate tradeDate;

    @Column(name = "settlement_date", nullable = false)
    private LocalDate settlementDate;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private InvestmentTransactionStatus status = InvestmentTransactionStatus.CONFIRMED;

    @Enumerated(EnumType.STRING)
    @Column(name = "allocation_method", length = 20)
    private LotAllocationMethod allocationMethod;

    @Column(nullable = false)
    private int revision = 1;

    @Column(name = "projected_calculation_revision", nullable = false)
    private int projectedCalculationRevision = 0;

    @Column(name = "idempotency_key", nullable = false, length = 128)
    private String idempotencyKey;

    @Column(name = "request_fingerprint", nullable = false, length = 64)
    private String requestFingerprint;

    @Column(nullable = false, updatable = false)
    private Instant createdAt;

    protected InvestmentTransaction() {
    }

    public InvestmentTransaction(
            User owner,
            Portfolio portfolio,
            InvestmentInstrument instrument,
            InvestmentTransactionSide side,
            BigDecimal quantity,
            BigDecimal unitPrice,
            BigDecimal fees,
            BigDecimal grossAmount,
            BigDecimal netAmount,
            String currency,
            LocalDate tradeDate,
            LocalDate settlementDate,
            String idempotencyKey,
            String requestFingerprint) {
        this(owner, portfolio, instrument, null, side, quantity, unitPrice, fees, grossAmount,
                netAmount, currency, tradeDate, settlementDate, idempotencyKey, requestFingerprint);
    }

    public InvestmentTransaction(
            User owner,
            Portfolio portfolio,
            InvestmentInstrument instrument,
            Account settlementAccount,
            InvestmentTransactionSide side,
            BigDecimal quantity,
            BigDecimal unitPrice,
            BigDecimal fees,
            BigDecimal grossAmount,
            BigDecimal netAmount,
            String currency,
            LocalDate tradeDate,
            LocalDate settlementDate,
            String idempotencyKey,
            String requestFingerprint) {
        this.owner = owner;
        this.portfolio = portfolio;
        this.instrument = instrument;
        this.settlementAccount = settlementAccount;
        this.side = side;
        this.quantity = quantity;
        this.unitPrice = unitPrice;
        this.fees = fees;
        this.grossAmount = grossAmount;
        this.netAmount = netAmount;
        this.currency = currency;
        this.tradeDate = tradeDate;
        this.settlementDate = settlementDate;
        this.idempotencyKey = idempotencyKey;
        this.requestFingerprint = requestFingerprint;
        this.status = InvestmentTransactionStatus.CONFIRMED;
    }

    public void correct(
            InvestmentTransactionSide side,
            BigDecimal quantity,
            BigDecimal unitPrice,
            BigDecimal fees,
            BigDecimal grossAmount,
            BigDecimal netAmount,
            LocalDate tradeDate,
            LocalDate settlementDate,
            LotAllocationMethod allocationMethod) {
        if (side == null || quantity == null || quantity.signum() <= 0
                || unitPrice == null || unitPrice.signum() <= 0
                || fees == null || fees.signum() < 0
                || grossAmount == null || grossAmount.signum() <= 0
                || netAmount == null || netAmount.signum() <= 0
                || tradeDate == null || settlementDate == null || settlementDate.isBefore(tradeDate)) {
            throw new IllegalArgumentException("Corrected investment transaction values are invalid");
        }
        if (side == InvestmentTransactionSide.BUY && allocationMethod != null) {
            throw new IllegalArgumentException("Lot allocation method only applies to sell transactions");
        }
        this.side = side;
        this.quantity = quantity;
        this.unitPrice = unitPrice;
        this.fees = fees;
        this.grossAmount = grossAmount;
        this.netAmount = netAmount;
        this.tradeDate = tradeDate;
        this.settlementDate = settlementDate;
        this.allocationMethod = allocationMethod;
        this.revision++;
    }

    public void cancel() {
        if (this.status != InvestmentTransactionStatus.CONFIRMED) {
            throw new IllegalStateException("Only confirmed investment transactions can be cancelled");
        }
        this.status = InvestmentTransactionStatus.CANCELLED;
        this.revision++;
    }

    @PrePersist
    protected void onCreate() {
        this.createdAt = Instant.now();
    }

    public UUID getId() { return id; }
    public User getOwner() { return owner; }
    public Portfolio getPortfolio() { return portfolio; }
    public InvestmentInstrument getInstrument() { return instrument; }
    public Account getSettlementAccount() { return settlementAccount; }
    public InvestmentTransactionSide getSide() { return side; }
    public BigDecimal getQuantity() { return quantity; }
    public BigDecimal getUnitPrice() { return unitPrice; }
    public BigDecimal getFees() { return fees; }
    public BigDecimal getGrossAmount() { return grossAmount; }
    public BigDecimal getNetAmount() { return netAmount; }
    public String getCurrency() { return currency; }
    public LocalDate getTradeDate() { return tradeDate; }
    public LocalDate getSettlementDate() { return settlementDate; }
    public InvestmentTransactionStatus getStatus() { return status; }
    public LotAllocationMethod getAllocationMethod() { return allocationMethod; }
    public void setAllocationMethod(LotAllocationMethod allocationMethod) {
        if (this.side != InvestmentTransactionSide.SELL && allocationMethod != null) {
            throw new IllegalArgumentException("Lot allocation method only applies to sell transactions");
        }
        this.allocationMethod = allocationMethod;
    }
    public int getRevision() { return revision; }
    public int getProjectedCalculationRevision() { return projectedCalculationRevision; }
    public void markProjectedAtRevision(int calculationRevision) {
        if (calculationRevision < this.projectedCalculationRevision) {
            throw new IllegalArgumentException("Projection revision cannot move backwards");
        }
        this.projectedCalculationRevision = calculationRevision;
    }
    public String getIdempotencyKey() { return idempotencyKey; }
    public String getRequestFingerprint() { return requestFingerprint; }
    public Instant getCreatedAt() { return createdAt; }
}
