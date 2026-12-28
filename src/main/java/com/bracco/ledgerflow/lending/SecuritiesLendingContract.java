package com.bracco.ledgerflow.lending;

import com.bracco.ledgerflow.account.Account;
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
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

@Entity
@Table(name = "securities_lending_contracts")
public class SecuritiesLendingContract {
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

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "account_id", nullable = false, updatable = false)
    private Account settlementAccount;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private LendingDirection direction;

    @Column(nullable = false, precision = 24, scale = 8)
    private BigDecimal quantity;

    @Column(name = "annual_fee_rate", nullable = false, precision = 16, scale = 8)
    private BigDecimal annualFeeRate;

    @Column(name = "collateral_percent", precision = 16, scale = 8)
    private BigDecimal collateralPercent;

    @Column(name = "start_date", nullable = false)
    private LocalDate startDate;

    @Column(name = "end_date")
    private LocalDate endDate;

    @Column(length = 150)
    private String counterparty;

    @Column(name = "contract_reference", length = 100)
    private String contractReference;

    @Column(length = 500)
    private String notes;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 12)
    private SecuritiesLendingStatus status = SecuritiesLendingStatus.OPEN;

    @Column(name = "close_reason", length = 500)
    private String closeReason;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "closed_at")
    private Instant closedAt;

    protected SecuritiesLendingContract() {}

    public SecuritiesLendingContract(
            User owner, Portfolio portfolio, InvestmentInstrument instrument, Account settlementAccount,
            LendingDirection direction, BigDecimal quantity, BigDecimal annualFeeRate,
            BigDecimal collateralPercent, LocalDate startDate, LocalDate endDate,
            String counterparty, String contractReference, String notes) {
        this.owner = owner;
        this.portfolio = portfolio;
        this.instrument = instrument;
        this.settlementAccount = settlementAccount;
        this.direction = direction;
        this.quantity = quantity;
        this.annualFeeRate = annualFeeRate;
        this.collateralPercent = collateralPercent;
        this.startDate = startDate;
        this.endDate = endDate;
        this.counterparty = counterparty;
        this.contractReference = contractReference;
        this.notes = notes;
    }

    public void close(String reason) {
        if (status != SecuritiesLendingStatus.OPEN) {
            throw new IllegalStateException("Only open securities lending contracts can be closed");
        }
        status = SecuritiesLendingStatus.CLOSED;
        closeReason = reason;
        closedAt = Instant.now();
    }

    @PrePersist
    protected void onCreate() {
        if (createdAt == null) createdAt = Instant.now();
    }

    public UUID getId() { return id; }
    public User getOwner() { return owner; }
    public Portfolio getPortfolio() { return portfolio; }
    public InvestmentInstrument getInstrument() { return instrument; }
    public Account getSettlementAccount() { return settlementAccount; }
    public LendingDirection getDirection() { return direction; }
    public BigDecimal getQuantity() { return quantity; }
    public BigDecimal getAnnualFeeRate() { return annualFeeRate; }
    public BigDecimal getCollateralPercent() { return collateralPercent; }
    public LocalDate getStartDate() { return startDate; }
    public LocalDate getEndDate() { return endDate; }
    public String getCounterparty() { return counterparty; }
    public String getContractReference() { return contractReference; }
    public String getNotes() { return notes; }
    public SecuritiesLendingStatus getStatus() { return status; }
    public String getCloseReason() { return closeReason; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getClosedAt() { return closedAt; }
}
