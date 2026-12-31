package com.bracco.ledgerflow.portfolio;

import com.bracco.ledgerflow.investment.LotAccountingResult;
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

    @Column(name = "market_price", precision = 24, scale = 8)
    private BigDecimal marketPrice;

    @Column(name = "market_value", precision = 24, scale = 8)
    private BigDecimal marketValue;

    @Column(name = "unrealized_pnl", precision = 24, scale = 8)
    private BigDecimal unrealizedPnl;

    @Column(name = "price_at")
    private Instant priceAt;

    @Column(name = "last_price_event_id")
    private UUID lastPriceEventId;

    @Column(name = "last_price_event_at")
    private Instant lastPriceEventAt;

    @Column(name = "calculation_version", nullable = false)
    private int calculationVersion = 1;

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
        apply(side, transactionQuantity, netAmount, (BigDecimal) null, eventId, eventAt);
    }

    public void apply(
            InvestmentTransactionSide side,
            BigDecimal transactionQuantity,
            BigDecimal netAmount,
            BigDecimal allocatedCostBasis,
            UUID eventId,
            Instant eventAt) {
        BigDecimal longCost = allocatedCostBasis;
        if (side == InvestmentTransactionSide.SELL && longCost == null) {
            BigDecimal availableLong = quantity.max(BigDecimal.ZERO);
            BigDecimal longQuantity = transactionQuantity.min(availableLong);
            longCost = averageCost.multiply(longQuantity).setScale(SCALE, RoundingMode.HALF_UP);
        }
        apply(side, transactionQuantity, netAmount,
                new LotAccountingResult(
                        longCost == null ? BigDecimal.ZERO.setScale(SCALE) : longCost,
                        BigDecimal.ZERO.setScale(SCALE)),
                eventId, eventAt);
    }

    public void apply(
            InvestmentTransactionSide side,
            BigDecimal transactionQuantity,
            BigDecimal netAmount,
            LotAccountingResult lotAccounting,
            UUID eventId,
            Instant eventAt) {
        if (transactionQuantity == null || transactionQuantity.signum() <= 0
                || netAmount == null || netAmount.signum() < 0
                || lotAccounting == null || lotAccounting.longCostRemoved().signum() < 0
                || lotAccounting.shortProceeds().signum() < 0) {
            throw new IllegalArgumentException("Invalid investment position event values");
        }

        if (side == InvestmentTransactionSide.BUY) {
            applyBuy(transactionQuantity, netAmount, lotAccounting);
        } else if (side == InvestmentTransactionSide.SELL) {
            applySell(transactionQuantity, netAmount, lotAccounting);
        } else {
            throw new IllegalArgumentException("Unsupported investment transaction side: " + side);
        }

        if (this.marketPrice != null) {
            updateMarketValuation();
        }
        this.lastEventId = eventId;
        this.lastEventAt = eventAt;
    }

    private void applyBuy(
            BigDecimal transactionQuantity,
            BigDecimal netAmount,
            LotAccountingResult lotAccounting) {
        if (this.quantity.signum() >= 0) {
            this.quantity = this.quantity.add(transactionQuantity).setScale(SCALE, RoundingMode.UNNECESSARY);
            this.costBasis = this.costBasis.add(netAmount).setScale(SCALE, RoundingMode.UNNECESSARY);
            this.averageCost = this.costBasis.divide(this.quantity, SCALE, RoundingMode.HALF_UP);
            return;
        }

        BigDecimal shortQuantity = this.quantity.abs();
        BigDecimal coveredQuantity = transactionQuantity.min(shortQuantity);
        BigDecimal coverProceeds = lotAccounting.shortProceeds().setScale(SCALE, RoundingMode.UNNECESSARY);
        BigDecimal coverCost = proportionalAmount(netAmount, coveredQuantity, transactionQuantity);
        if (coverProceeds.compareTo(this.costBasis) > 0) {
            throw new IllegalStateException("Allocated short proceeds exceed the open short position proceeds");
        }
        this.realizedPnl = this.realizedPnl.add(coverProceeds.subtract(coverCost))
                .setScale(SCALE, RoundingMode.HALF_UP);

        BigDecimal remainingShortQuantity = shortQuantity.subtract(coveredQuantity).setScale(SCALE);
        BigDecimal remainingShortProceeds = this.costBasis.subtract(coverProceeds).setScale(SCALE, RoundingMode.HALF_UP);
        BigDecimal excessBuyQuantity = transactionQuantity.subtract(coveredQuantity).setScale(SCALE);
        if (remainingShortQuantity.signum() > 0) {
            this.quantity = remainingShortQuantity.negate().setScale(SCALE);
            this.costBasis = remainingShortProceeds;
            this.averageCost = this.costBasis.divide(remainingShortQuantity, SCALE, RoundingMode.HALF_UP);
        } else if (excessBuyQuantity.signum() > 0) {
            BigDecimal excessCost = netAmount.subtract(coverCost).setScale(SCALE, RoundingMode.HALF_UP);
            this.quantity = excessBuyQuantity;
            this.costBasis = excessCost;
            this.averageCost = excessCost.divide(excessBuyQuantity, SCALE, RoundingMode.HALF_UP);
        } else {
            this.quantity = BigDecimal.ZERO.setScale(SCALE);
            this.costBasis = BigDecimal.ZERO.setScale(SCALE);
            this.averageCost = BigDecimal.ZERO.setScale(SCALE);
        }
    }

    private void applySell(
            BigDecimal transactionQuantity,
            BigDecimal netAmount,
            LotAccountingResult lotAccounting) {
        BigDecimal availableLong = this.quantity.max(BigDecimal.ZERO);
        BigDecimal longQuantitySold = transactionQuantity.min(availableLong);
        BigDecimal shortQuantityOpened = transactionQuantity.subtract(longQuantitySold).setScale(SCALE);
        BigDecimal longCostRemoved = lotAccounting.longCostRemoved().setScale(SCALE, RoundingMode.UNNECESSARY);
        BigDecimal longProceeds = proportionalAmount(netAmount, longQuantitySold, transactionQuantity);
        BigDecimal shortProceeds = lotAccounting.shortProceeds().setScale(SCALE, RoundingMode.UNNECESSARY);

        if (longCostRemoved.compareTo(this.costBasis) > 0) {
            throw new IllegalStateException("Allocated cost basis exceeds the portfolio position cost basis");
        }
        BigDecimal remainingLongQuantity = availableLong.subtract(longQuantitySold).setScale(SCALE);
        BigDecimal remainingLongCost = this.quantity.signum() > 0
                ? this.costBasis.subtract(longCostRemoved).setScale(SCALE, RoundingMode.HALF_UP)
                : BigDecimal.ZERO.setScale(SCALE);
        if (remainingLongQuantity.signum() > 0) {
            this.quantity = remainingLongQuantity;
            this.costBasis = remainingLongCost;
            this.averageCost = remainingLongCost.divide(remainingLongQuantity, SCALE, RoundingMode.HALF_UP);
        } else if (shortQuantityOpened.signum() > 0) {
            BigDecimal existingShortQuantity = this.quantity.signum() < 0
                    ? this.quantity.abs() : BigDecimal.ZERO.setScale(SCALE);
            BigDecimal existingShortProceeds = this.quantity.signum() < 0
                    ? this.costBasis : BigDecimal.ZERO.setScale(SCALE);
            BigDecimal totalShortQuantity = existingShortQuantity.add(shortQuantityOpened).setScale(SCALE);
            BigDecimal totalShortProceeds = existingShortProceeds.add(shortProceeds).setScale(SCALE, RoundingMode.HALF_UP);
            this.quantity = totalShortQuantity.negate().setScale(SCALE);
            this.costBasis = totalShortProceeds;
            this.averageCost = totalShortProceeds.divide(totalShortQuantity, SCALE, RoundingMode.HALF_UP);
        } else {
            this.quantity = BigDecimal.ZERO.setScale(SCALE);
            this.costBasis = BigDecimal.ZERO.setScale(SCALE);
            this.averageCost = BigDecimal.ZERO.setScale(SCALE);
        }

        this.realizedPnl = this.realizedPnl.add(longProceeds.subtract(longCostRemoved))
                .setScale(SCALE, RoundingMode.HALF_UP);
    }

    public void applyBondPayment(
            BigDecimal quantityDelta, BigDecimal costBasisDelta, UUID eventId, Instant eventAt) {
        applyCorporateAction(quantityDelta, costBasisDelta, eventId, eventAt);
    }

    public void applyCorporateAction(
            BigDecimal quantityDelta,
            BigDecimal costBasisDelta,
            UUID eventId,
            Instant eventAt) {
        if (quantityDelta == null || costBasisDelta == null || eventId == null || eventAt == null) {
            throw new IllegalArgumentException("Corporate action position values are required");
        }
        BigDecimal nextQuantity = quantity.add(quantityDelta).setScale(SCALE, RoundingMode.HALF_UP);
        BigDecimal nextCostBasis = costBasis.add(costBasisDelta).setScale(SCALE, RoundingMode.HALF_UP);
        if (nextQuantity.signum() < 0 || nextCostBasis.signum() < 0
                || (nextQuantity.signum() == 0 && nextCostBasis.signum() > 0)) {
            throw new IllegalStateException("Corporate action cannot create a negative or unbalanced position");
        }
        this.quantity = nextQuantity;
        this.costBasis = nextCostBasis;
        this.averageCost = nextQuantity.signum() == 0
                ? BigDecimal.ZERO.setScale(SCALE)
                : nextCostBasis.divide(nextQuantity, SCALE, RoundingMode.HALF_UP);
        if (this.marketPrice != null) {
            updateMarketValuation();
        }
        this.lastEventId = eventId;
        this.lastEventAt = eventAt;
    }

    private BigDecimal proportionalAmount(BigDecimal total, BigDecimal part, BigDecimal whole) {
        if (part.signum() == 0) {
            return BigDecimal.ZERO.setScale(SCALE);
        }
        if (part.compareTo(whole) == 0) {
            return total.setScale(SCALE, RoundingMode.UNNECESSARY);
        }
        return total.multiply(part).divide(whole, SCALE, RoundingMode.HALF_UP);
    }

    private void updateMarketValuation() {
        PositionValuation valuation = PositionValuation.calculate(quantity, costBasis, marketPrice);
        this.marketValue = valuation.marketValue();
        this.unrealizedPnl = valuation.unrealizedPnl();
    }

    public void resetForReprocessing(
            int newCalculationVersion,
            BigDecimal baselineQuantity,
            BigDecimal baselineCostBasis,
            BigDecimal baselineRealizedPnl,
            UUID eventId,
            Instant eventAt) {
        if (newCalculationVersion <= this.calculationVersion
                || baselineQuantity == null || baselineQuantity.signum() < 0
                || baselineCostBasis == null || baselineCostBasis.signum() < 0
                || baselineRealizedPnl == null || eventId == null || eventAt == null) {
            throw new IllegalArgumentException("Invalid portfolio position rebuild baseline");
        }
        this.calculationVersion = newCalculationVersion;
        this.quantity = baselineQuantity.setScale(SCALE, RoundingMode.UNNECESSARY);
        this.costBasis = baselineCostBasis.setScale(SCALE, RoundingMode.UNNECESSARY);
        this.averageCost = this.quantity.signum() == 0
                ? BigDecimal.ZERO.setScale(SCALE)
                : this.costBasis.divide(this.quantity, SCALE, RoundingMode.HALF_UP);
        this.realizedPnl = baselineRealizedPnl.setScale(SCALE, RoundingMode.HALF_UP);
        if (this.marketPrice != null) {
            updateMarketValuation();
        }
        this.lastEventId = eventId;
        this.lastEventAt = eventAt;
    }

    /**
     * Applies a market-price snapshot. Older snapshots are ignored so delayed
     * messages cannot roll a position's valuation backwards.
     */
    public boolean updateMarketPrice(
            BigDecimal price,
            String priceCurrency,
            Instant effectiveAt,
            UUID eventId,
            Instant eventAt) {
        if (price == null || price.signum() <= 0 || effectiveAt == null || eventId == null || eventAt == null) {
            throw new IllegalArgumentException("A valid market price event is required");
        }
        if (!this.currency.equals(priceCurrency)) {
            throw new IllegalStateException("Market price currency does not match the portfolio position");
        }
        if (this.priceAt != null && effectiveAt.isBefore(this.priceAt)) {
            return false;
        }
        if (this.priceAt != null && effectiveAt.equals(this.priceAt)
                && this.lastPriceEventAt != null && eventAt.isBefore(this.lastPriceEventAt)) {
            return false;
        }

        this.marketPrice = price.setScale(SCALE, RoundingMode.UNNECESSARY);
        updateMarketValuation();
        this.priceAt = effectiveAt;
        this.lastPriceEventId = eventId;
        this.lastPriceEventAt = eventAt;
        return true;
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
    public BigDecimal getMarketPrice() { return marketPrice; }
    public BigDecimal getMarketValue() { return marketValue; }
    public BigDecimal getUnrealizedPnl() { return unrealizedPnl; }
    public Instant getPriceAt() { return priceAt; }
    public UUID getLastPriceEventId() { return lastPriceEventId; }
    public Instant getLastPriceEventAt() { return lastPriceEventAt; }
    public int getCalculationVersion() { return calculationVersion; }
    public UUID getLastEventId() { return lastEventId; }
    public Instant getLastEventAt() { return lastEventAt; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
}
