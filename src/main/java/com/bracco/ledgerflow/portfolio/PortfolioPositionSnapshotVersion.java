package com.bracco.ledgerflow.portfolio;

import com.github.f4b6a3.uuid.UuidCreator;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "portfolio_position_snapshot_versions")
public class PortfolioPositionSnapshotVersion {
    @Id
    @Column(nullable = false, updatable = false)
    private UUID id = UuidCreator.getTimeOrderedEpoch();

    @Column(name = "portfolio_id", nullable = false, updatable = false)
    private UUID portfolioId;

    @Column(name = "instrument_id", nullable = false, updatable = false)
    private UUID instrumentId;

    @Column(name = "reference_date", nullable = false, updatable = false)
    private LocalDate referenceDate;

    @Column(name = "version_number", nullable = false, updatable = false)
    private int versionNumber;

    @Enumerated(EnumType.STRING)
    @Column(name = "snapshot_type", nullable = false, length = 16, updatable = false)
    private PortfolioPositionSnapshotType snapshotType;

    @Column(nullable = false, precision = 24, scale = 8, updatable = false)
    private BigDecimal quantity;

    @Column(name = "average_cost", nullable = false, precision = 24, scale = 8, updatable = false)
    private BigDecimal averageCost;

    @Column(name = "cost_basis", nullable = false, precision = 24, scale = 8, updatable = false)
    private BigDecimal costBasis;

    @Column(name = "closing_price", precision = 24, scale = 8, updatable = false)
    private BigDecimal closingPrice;

    @Column(name = "market_value", precision = 24, scale = 8, updatable = false)
    private BigDecimal marketValue;

    @Column(name = "realized_pnl", nullable = false, precision = 24, scale = 8, updatable = false)
    private BigDecimal realizedPnl;

    @Column(name = "unrealized_pnl", precision = 24, scale = 8, updatable = false)
    private BigDecimal unrealizedPnl;

    @Column(name = "purchase_amount", nullable = false, precision = 24, scale = 8, updatable = false)
    private BigDecimal purchaseAmount;

    @Column(name = "sale_amount", nullable = false, precision = 24, scale = 8, updatable = false)
    private BigDecimal saleAmount;

    @Column(name = "cash_distributions_received_amount", nullable = false, precision = 24, scale = 8, updatable = false)
    private BigDecimal cashDistributionsReceivedAmount;

    @Column(nullable = false, length = 3, updatable = false)
    private String currency;

    @Column(name = "calculation_version", nullable = false, updatable = false)
    private int calculationVersion;

    @Column(name = "recalculation_run_id", updatable = false)
    private UUID recalculationRunId;

    @Column(name = "calculated_at", nullable = false, updatable = false)
    private Instant calculatedAt;

    @Column(name = "recorded_at", nullable = false, updatable = false)
    private Instant recordedAt;

    @Column(name = "supersedes_version_id", updatable = false)
    private UUID supersedesVersionId;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "source_data_reference", nullable = false, columnDefinition = "jsonb", updatable = false)
    private Map<String, Object> sourceDataReference = new LinkedHashMap<>();

    @Column(name = "source_fingerprint", nullable = false, length = 64, updatable = false)
    private String sourceFingerprint;

    @Enumerated(EnumType.STRING)
    @Column(name = "quality_status", nullable = false, length = 16, updatable = false)
    private PortfolioSnapshotQualityStatus qualityStatus;

    @Column(name = "price_reference_id", updatable = false)
    private UUID priceReferenceId;

    @Column(name = "price_source", length = 40, updatable = false)
    private String priceSource;

    @Column(name = "price_value", precision = 24, scale = 8, updatable = false)
    private BigDecimal priceValue;

    @Column(name = "price_currency", length = 3, updatable = false)
    private String priceCurrency;

    @Column(name = "price_effective_at", updatable = false)
    private Instant priceEffectiveAt;

    @Column(name = "price_recorded_at", updatable = false)
    private Instant priceRecordedAt;

    @Column(name = "fx_reference_id", updatable = false)
    private UUID fxReferenceId;

    @Column(name = "fx_source", length = 40, updatable = false)
    private String fxSource;

    @Column(name = "fx_rate", precision = 24, scale = 12, updatable = false)
    private BigDecimal fxRate;

    @Column(name = "fx_from_currency", length = 3, updatable = false)
    private String fxFromCurrency;

    @Column(name = "fx_to_currency", length = 3, updatable = false)
    private String fxToCurrency;

    @Column(name = "fx_effective_at", updatable = false)
    private Instant fxEffectiveAt;

    @Column(name = "fx_recorded_at", updatable = false)
    private Instant fxRecordedAt;

    protected PortfolioPositionSnapshotVersion() {
    }

    public PortfolioPositionSnapshotVersion(
            UUID portfolioId,
            UUID instrumentId,
            LocalDate referenceDate,
            int versionNumber,
            PortfolioPositionSnapshotType snapshotType,
            BigDecimal quantity,
            BigDecimal averageCost,
            BigDecimal costBasis,
            BigDecimal closingPrice,
            BigDecimal marketValue,
            BigDecimal realizedPnl,
            BigDecimal unrealizedPnl,
            BigDecimal purchaseAmount,
            BigDecimal saleAmount,
            BigDecimal cashDistributionsReceivedAmount,
            String currency,
            int calculationVersion,
            UUID recalculationRunId,
            Instant calculatedAt,
            UUID supersedesVersionId,
            Map<String, Object> sourceDataReference,
            String sourceFingerprint,
            PortfolioSnapshotQualityStatus qualityStatus,
            UUID priceReferenceId,
            String priceSource,
            BigDecimal priceValue,
            String priceCurrency,
            Instant priceEffectiveAt,
            Instant priceRecordedAt,
            UUID fxReferenceId,
            String fxSource,
            BigDecimal fxRate,
            String fxFromCurrency,
            String fxToCurrency,
            Instant fxEffectiveAt,
            Instant fxRecordedAt) {
        if (portfolioId == null || instrumentId == null || referenceDate == null || versionNumber <= 0
                || snapshotType == null || quantity == null || averageCost == null || costBasis == null
                || realizedPnl == null || purchaseAmount == null || saleAmount == null
                || cashDistributionsReceivedAmount == null || currency == null || currency.length() != 3
                || calculationVersion <= 0 || calculatedAt == null || sourceFingerprint == null
                || sourceFingerprint.length() != 64 || qualityStatus == null) {
            throw new IllegalArgumentException("Position snapshot version values are invalid");
        }
        if ((snapshotType == PortfolioPositionSnapshotType.ORIGINAL && supersedesVersionId != null)
                || (snapshotType == PortfolioPositionSnapshotType.RESTATED && supersedesVersionId == null)) {
            throw new IllegalArgumentException("Position snapshot version lineage is invalid");
        }
        this.portfolioId = portfolioId;
        this.instrumentId = instrumentId;
        this.referenceDate = referenceDate;
        this.versionNumber = versionNumber;
        this.snapshotType = snapshotType;
        this.quantity = quantity;
        this.averageCost = averageCost;
        this.costBasis = costBasis;
        this.closingPrice = closingPrice;
        this.marketValue = marketValue;
        this.realizedPnl = realizedPnl;
        this.unrealizedPnl = unrealizedPnl;
        this.purchaseAmount = purchaseAmount;
        this.saleAmount = saleAmount;
        this.cashDistributionsReceivedAmount = cashDistributionsReceivedAmount;
        this.currency = currency;
        this.calculationVersion = calculationVersion;
        this.recalculationRunId = recalculationRunId;
        this.calculatedAt = calculatedAt;
        this.recordedAt = Instant.now();
        this.supersedesVersionId = supersedesVersionId;
        this.sourceDataReference = sourceDataReference == null
                ? new LinkedHashMap<>() : new LinkedHashMap<>(sourceDataReference);
        this.sourceFingerprint = sourceFingerprint;
        this.qualityStatus = qualityStatus;
        this.priceReferenceId = priceReferenceId;
        this.priceSource = priceSource;
        this.priceValue = priceValue;
        this.priceCurrency = priceCurrency;
        this.priceEffectiveAt = priceEffectiveAt;
        this.priceRecordedAt = priceRecordedAt;
        this.fxReferenceId = fxReferenceId;
        this.fxSource = fxSource;
        this.fxRate = fxRate;
        this.fxFromCurrency = fxFromCurrency;
        this.fxToCurrency = fxToCurrency;
        this.fxEffectiveAt = fxEffectiveAt;
        this.fxRecordedAt = fxRecordedAt;
    }

    public UUID getId() { return id; }
    public UUID getPortfolioId() { return portfolioId; }
    public UUID getInstrumentId() { return instrumentId; }
    public LocalDate getReferenceDate() { return referenceDate; }
    public int getVersionNumber() { return versionNumber; }
    public PortfolioPositionSnapshotType getSnapshotType() { return snapshotType; }
    public BigDecimal getQuantity() { return quantity; }
    public BigDecimal getAverageCost() { return averageCost; }
    public BigDecimal getCostBasis() { return costBasis; }
    public BigDecimal getClosingPrice() { return closingPrice; }
    public BigDecimal getMarketValue() { return marketValue; }
    public BigDecimal getRealizedPnl() { return realizedPnl; }
    public BigDecimal getUnrealizedPnl() { return unrealizedPnl; }
    public BigDecimal getPurchaseAmount() { return purchaseAmount; }
    public BigDecimal getSaleAmount() { return saleAmount; }
    public BigDecimal getCashDistributionsReceivedAmount() { return cashDistributionsReceivedAmount; }
    public String getCurrency() { return currency; }
    public int getCalculationVersion() { return calculationVersion; }
    public UUID getRecalculationRunId() { return recalculationRunId; }
    public Instant getCalculatedAt() { return calculatedAt; }
    public Instant getRecordedAt() { return recordedAt; }
    public UUID getSupersedesVersionId() { return supersedesVersionId; }
    public Map<String, Object> getSourceDataReference() {
        return java.util.Collections.unmodifiableMap(new LinkedHashMap<>(sourceDataReference));
    }
    public String getSourceFingerprint() { return sourceFingerprint; }
    public PortfolioSnapshotQualityStatus getQualityStatus() { return qualityStatus; }
    public UUID getPriceReferenceId() { return priceReferenceId; }
    public String getPriceSource() { return priceSource; }
    public BigDecimal getPriceValue() { return priceValue; }
    public String getPriceCurrency() { return priceCurrency; }
    public Instant getPriceEffectiveAt() { return priceEffectiveAt; }
    public Instant getPriceRecordedAt() { return priceRecordedAt; }
    public UUID getFxReferenceId() { return fxReferenceId; }
    public String getFxSource() { return fxSource; }
    public BigDecimal getFxRate() { return fxRate; }
    public String getFxFromCurrency() { return fxFromCurrency; }
    public String getFxToCurrency() { return fxToCurrency; }
    public Instant getFxEffectiveAt() { return fxEffectiveAt; }
    public Instant getFxRecordedAt() { return fxRecordedAt; }
}
