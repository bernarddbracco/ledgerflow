package com.bracco.ledgerflow.portfolio;

import com.github.f4b6a3.uuid.UuidCreator;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

@Entity
@Table(
        name = "portfolio_position_snapshots",
        uniqueConstraints = @UniqueConstraint(
                name = "uk_portfolio_position_snapshot_day",
                columnNames = {"portfolio_id", "instrument_id", "reference_date"}
        )
)
public class PortfolioPositionSnapshot {
    @Id
    @Column(nullable = false, updatable = false)
    private UUID id = UuidCreator.getTimeOrderedEpoch();

    @Column(name = "portfolio_id", nullable = false, updatable = false)
    private UUID portfolioId;

    @Column(name = "instrument_id", nullable = false, updatable = false)
    private UUID instrumentId;

    @Column(name = "reference_date", nullable = false, updatable = false)
    private LocalDate referenceDate;

    @Column(nullable = false, precision = 24, scale = 8)
    private BigDecimal quantity;

    @Column(name = "average_cost", nullable = false, precision = 24, scale = 8)
    private BigDecimal averageCost;

    @Column(name = "cost_basis", nullable = false, precision = 24, scale = 8)
    private BigDecimal costBasis;

    @Column(name = "closing_price", precision = 24, scale = 8)
    private BigDecimal closingPrice;

    @Column(name = "market_value", precision = 24, scale = 8)
    private BigDecimal marketValue;

    @Column(name = "realized_pnl", nullable = false, precision = 24, scale = 8)
    private BigDecimal realizedPnl;

    @Column(name = "unrealized_pnl", precision = 24, scale = 8)
    private BigDecimal unrealizedPnl;

    @Column(nullable = false, length = 3)
    private String currency;

    @Column(name = "calculation_version", nullable = false)
    private int calculationVersion;

    @Column(name = "calculated_at", nullable = false)
    private Instant calculatedAt;

    @Column(name = "purchase_amount", nullable = false, precision = 24, scale = 8)
    private BigDecimal purchaseAmount = BigDecimal.ZERO;

    @Column(name = "sale_amount", nullable = false, precision = 24, scale = 8)
    private BigDecimal saleAmount = BigDecimal.ZERO;

    @Column(name = "cash_distributions_received_amount", nullable = false, precision = 24, scale = 8)
    private BigDecimal cashDistributionsReceivedAmount = BigDecimal.ZERO;

    @Column(name = "quality_status", nullable = false, length = 16)
    private String qualityStatus = PortfolioSnapshotQualityStatus.PENDING.name();

    @Column(name = "current_version_id")
    private UUID currentVersionId;

    protected PortfolioPositionSnapshot() {
    }

    public PortfolioPositionSnapshot(PortfolioPositionSnapshotVersion version) {
        publish(version);
    }

    public void publish(PortfolioPositionSnapshotVersion version) {
        if (version == null) {
            throw new IllegalArgumentException("Position snapshot version is required");
        }
        if (portfolioId != null && (!portfolioId.equals(version.getPortfolioId())
                || !instrumentId.equals(version.getInstrumentId())
                || !referenceDate.equals(version.getReferenceDate()))) {
            throw new IllegalArgumentException("A snapshot can only publish a version for the same portfolio, instrument and date");
        }
        if (currentVersionId == null && version.getSnapshotType() != PortfolioPositionSnapshotType.ORIGINAL) {
            throw new IllegalStateException("The first published position snapshot version must be ORIGINAL");
        }
        if (currentVersionId != null
                && (version.getSnapshotType() != PortfolioPositionSnapshotType.RESTATED
                        || !currentVersionId.equals(version.getSupersedesVersionId()))) {
            throw new IllegalStateException("A new position snapshot version must supersede the currently published version");
        }
        portfolioId = version.getPortfolioId();
        instrumentId = version.getInstrumentId();
        referenceDate = version.getReferenceDate();
        quantity = version.getQuantity();
        averageCost = version.getAverageCost();
        costBasis = version.getCostBasis();
        closingPrice = version.getClosingPrice();
        marketValue = version.getMarketValue();
        realizedPnl = version.getRealizedPnl();
        unrealizedPnl = version.getUnrealizedPnl();
        currency = version.getCurrency();
        calculationVersion = version.getCalculationVersion();
        calculatedAt = version.getCalculatedAt();
        purchaseAmount = version.getPurchaseAmount();
        saleAmount = version.getSaleAmount();
        cashDistributionsReceivedAmount = version.getCashDistributionsReceivedAmount();
        qualityStatus = version.getQualityStatus().name();
        currentVersionId = version.getId();
    }

    public UUID getId() { return id; }
    public UUID getPortfolioId() { return portfolioId; }
    public UUID getInstrumentId() { return instrumentId; }
    public LocalDate getReferenceDate() { return referenceDate; }
    public BigDecimal getQuantity() { return quantity; }
    public BigDecimal getAverageCost() { return averageCost; }
    public BigDecimal getCostBasis() { return costBasis; }
    public BigDecimal getClosingPrice() { return closingPrice; }
    public BigDecimal getMarketValue() { return marketValue; }
    public BigDecimal getRealizedPnl() { return realizedPnl; }
    public BigDecimal getUnrealizedPnl() { return unrealizedPnl; }
    public String getCurrency() { return currency; }
    public int getCalculationVersion() { return calculationVersion; }
    public Instant getCalculatedAt() { return calculatedAt; }
    public BigDecimal getPurchaseAmount() { return purchaseAmount; }
    public BigDecimal getSaleAmount() { return saleAmount; }
    public BigDecimal getCashDistributionsReceivedAmount() { return cashDistributionsReceivedAmount; }
    public PortfolioSnapshotQualityStatus getQualityStatus() {
        return PortfolioSnapshotQualityStatus.valueOf(qualityStatus);
    }
    public UUID getCurrentVersionId() { return currentVersionId; }
}
