package com.bracco.ledgerflow.portfolio;

import com.bracco.ledgerflow.investment.InsufficientPositionException;
import com.bracco.ledgerflow.investment.InvestmentTransactionSide;
import com.bracco.ledgerflow.instrument.InvestmentInstrument;
import com.github.f4b6a3.uuid.UuidCreator;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(
        name = "portfolio_positions",
        uniqueConstraints = @UniqueConstraint(
                name = "uk_portfolio_positions_portfolio_instrument",
                columnNames = {"portfolio_id", "instrument_id"}
        )
)
public class PortfolioPosition {

    private static final int SCALE = 8;

    @Id
    @Column(nullable = false, updatable = false)
    private UUID id = UuidCreator.getTimeOrderedEpoch();

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "portfolio_id", nullable = false, updatable = false)
    private Portfolio portfolio;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "instrument_id", nullable = false, updatable = false)
    private InvestmentInstrument instrument;

    @Column(nullable = false, precision = 24, scale = 8)
    private BigDecimal quantity = BigDecimal.ZERO.setScale(SCALE);

    @Column(name = "average_cost", nullable = false, precision = 24, scale = 8)
    private BigDecimal averageCost = BigDecimal.ZERO.setScale(SCALE);

    @Column(name = "cost_basis", nullable = false, precision = 24, scale = 8)
    private BigDecimal costBasis = BigDecimal.ZERO.setScale(SCALE);

    @Column(name = "realized_pnl", nullable = false, precision = 24, scale = 8)
    private BigDecimal realizedPnl = BigDecimal.ZERO.setScale(SCALE);

    @Column(nullable = false, length = 3)
    private String currency;

    @Column(name = "last_event_id", nullable = false)
    private UUID lastEventId;

    @Column(name = "last_event_at", nullable = false)
    private Instant lastEventAt;

    @Column(nullable = false, updatable = false)
    private Instant createdAt;

    @Column(nullable = false)
    private Instant updatedAt;

    protected PortfolioPosition() {
    }

    public PortfolioPosition(Portfolio portfolio, InvestmentInstrument instrument, String currency) {
        this.portfolio = portfolio;
        this.instrument = instrument;
        this.currency = currency;
    }

    public void apply(
            InvestmentTransactionSide side,
            BigDecimal transactionQuantity,
            BigDecimal netAmount,
            UUID eventId,
            Instant eventAt) {
        if (transactionQuantity == null || transactionQuantity.signum() <= 0
                || netAmount == null || netAmount.signum() < 0) {
            throw new IllegalArgumentException("Invalid investment position event values");
        }

        if (side == InvestmentTransactionSide.BUY) {
            this.quantity = this.quantity.add(transactionQuantity).setScale(SCALE, RoundingMode.UNNECESSARY);
            this.costBasis = this.costBasis.add(netAmount).setScale(SCALE, RoundingMode.UNNECESSARY);
            this.averageCost = this.costBasis.divide(this.quantity, SCALE, RoundingMode.HALF_UP);
        } else if (side == InvestmentTransactionSide.SELL) {
            if (this.quantity.compareTo(transactionQuantity) < 0) {
                throw new InsufficientPositionException(this.instrument.getId());
            }
            BigDecimal costRemoved = this.averageCost.multiply(transactionQuantity)
                    .setScale(SCALE, RoundingMode.HALF_UP);
            BigDecimal remainingQuantity = this.quantity.subtract(transactionQuantity).setScale(SCALE);
            BigDecimal remainingCostBasis = this.costBasis.subtract(costRemoved).setScale(SCALE, RoundingMode.HALF_UP);
            if (remainingQuantity.signum() == 0) {
                this.quantity = BigDecimal.ZERO.setScale(SCALE);
                this.costBasis = BigDecimal.ZERO.setScale(SCALE);
                this.averageCost = BigDecimal.ZERO.setScale(SCALE);
            } else {
                if (remainingCostBasis.signum() < 0) {
                    throw new IllegalStateException("Position cost basis cannot become negative");
                }
                this.quantity = remainingQuantity;
                this.costBasis = remainingCostBasis;
                this.averageCost = this.costBasis.divide(this.quantity, SCALE, RoundingMode.HALF_UP);
            }
            this.realizedPnl = this.realizedPnl.add(netAmount.subtract(costRemoved))
                    .setScale(SCALE, RoundingMode.HALF_UP);
        } else {
            throw new IllegalArgumentException("Unsupported investment transaction side: " + side);
        }

        this.lastEventId = eventId;
        this.lastEventAt = eventAt;
    }

    @PrePersist
    protected void onCreate() {
        Instant now = Instant.now();
        this.createdAt = now;
        this.updatedAt = now;
    }

    @PreUpdate
    protected void onUpdate() {
        this.updatedAt = Instant.now();
    }

    public UUID getId() { return id; }
    public Portfolio getPortfolio() { return portfolio; }
    public InvestmentInstrument getInstrument() { return instrument; }
    public BigDecimal getQuantity() { return quantity; }
    public BigDecimal getAverageCost() { return averageCost; }
    public BigDecimal getCostBasis() { return costBasis; }
    public BigDecimal getRealizedPnl() { return realizedPnl; }
    public String getCurrency() { return currency; }
    public UUID getLastEventId() { return lastEventId; }
    public Instant getLastEventAt() { return lastEventAt; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
}
