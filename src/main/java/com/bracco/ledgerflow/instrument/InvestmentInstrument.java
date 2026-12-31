package com.bracco.ledgerflow.instrument;

import com.github.f4b6a3.uuid.UuidCreator;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

@Entity
@Table(name = "investment_instruments", uniqueConstraints = @UniqueConstraint(name = "uk_instruments_isin", columnNames = {"isin"}))
public class InvestmentInstrument {

    @Id
    @Column(nullable = false, updatable = false)
    private UUID id = UuidCreator.getTimeOrderedEpoch();

    @Column(nullable = false, length = 40)
    private String code;

    @Column(name = "normalized_code", nullable = false, length = 40)
    private String normalizedCode;

    @Column(nullable = false, length = 150)
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(name = "asset_class", nullable = false, length = 30)
    private AssetClass assetClass;

    @Column(nullable = false, length = 3)
    private String currency;

    @Column(length = 12)
    private String isin;

    @Column(name = "cvm_cnpj", length = 14)
    private String cvmCnpj;

    @Column(name = "cvm_fund_registration_id", length = 100)
    private String cvmFundRegistrationId;

    @Column(name = "cvm_class_registration_id", length = 100)
    private String cvmClassRegistrationId;

    @Column(name = "cvm_subclass_id", length = 100)
    private String cvmSubclassId;

    @Column(length = 150)
    private String issuer;

    @Column(length = 30)
    private String exchange;

    @Column(name = "maturity_date")
    private LocalDate maturityDate;

    @Column(name = "futures_point_value", precision = 24, scale = 8)
    private BigDecimal futuresPointValue;

    @Enumerated(EnumType.STRING)
    @Column(name = "fund_type", length = 30)
    private FundType fundType;

    @Enumerated(EnumType.STRING)
    @Column(name = "fund_domicile", length = 20)
    private FundDomicile fundDomicile;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private InstrumentStatus status = InstrumentStatus.ACTIVE;

    @Column(nullable = false, updatable = false)
    private Instant createdAt;

    @Column(nullable = false)
    private Instant updatedAt;

    protected InvestmentInstrument() {
    }

    public InvestmentInstrument(
            String code,
            String normalizedCode,
            String name,
            AssetClass assetClass,
            String currency,
            String isin,
            String issuer,
            String exchange,
            LocalDate maturityDate) {
        this(code, normalizedCode, name, assetClass, currency, isin, issuer, exchange,
                maturityDate, null, null);
    }

    public InvestmentInstrument(
            String code,
            String normalizedCode,
            String name,
            AssetClass assetClass,
            String currency,
            String isin,
            String issuer,
            String exchange,
            LocalDate maturityDate,
            BigDecimal futuresPointValue,
            FundType fundType) {
        this.code = code;
        this.normalizedCode = normalizedCode;
        this.name = name;
        this.assetClass = assetClass;
        this.currency = currency;
        this.isin = isin;
        this.issuer = issuer;
        this.exchange = exchange;
        this.maturityDate = maturityDate;
        this.futuresPointValue = futuresPointValue;
        this.fundType = fundType;
        if (assetClass == AssetClass.INVESTMENT_FUND || assetClass == AssetClass.ETF
                || assetClass == AssetClass.REAL_ESTATE_FUND) {
            this.fundDomicile = FundDomicile.ONSHORE;
        }
        this.status = InstrumentStatus.ACTIVE;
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

    public void updateDetails(
            String code,
            String normalizedCode,
            String name,
            AssetClass assetClass,
            String currency,
            String isin,
            String issuer,
            String exchange,
            LocalDate maturityDate) {
        updateDetails(code, normalizedCode, name, assetClass, currency, isin, issuer,
                exchange, maturityDate, null, null);
    }

    public void updateDetails(
            String code,
            String normalizedCode,
            String name,
            AssetClass assetClass,
            String currency,
            String isin,
            String issuer,
            String exchange,
            LocalDate maturityDate,
            BigDecimal futuresPointValue,
            FundType fundType) {
        this.code = code;
        this.normalizedCode = normalizedCode;
        this.name = name;
        this.assetClass = assetClass;
        this.currency = currency;
        this.isin = isin;
        this.issuer = issuer;
        this.exchange = exchange;
        this.maturityDate = maturityDate;
        this.futuresPointValue = futuresPointValue;
        this.fundType = fundType;
        if (assetClass == AssetClass.INVESTMENT_FUND || assetClass == AssetClass.ETF
                || assetClass == AssetClass.REAL_ESTATE_FUND) {
            if (this.fundDomicile == null) this.fundDomicile = FundDomicile.ONSHORE;
        } else {
            this.fundDomicile = null;
        }
    }

    public void deactivate() {
        this.status = InstrumentStatus.INACTIVE;
    }

    public void activate() {
        this.status = InstrumentStatus.ACTIVE;
    }

    public UUID getId() { return id; }
    public String getCode() { return code; }
    public String getNormalizedCode() { return normalizedCode; }
    public String getName() { return name; }
    public AssetClass getAssetClass() { return assetClass; }
    public String getCurrency() { return currency; }
    public String getIsin() { return isin; }
    public String getCvmCnpj() { return cvmCnpj; }
    public void assignCvmCnpj(String cnpj) { this.cvmCnpj = cnpj; }
    public String getCvmFundRegistrationId() { return cvmFundRegistrationId; }
    public String getCvmClassRegistrationId() { return cvmClassRegistrationId; }
    public String getCvmSubclassId() { return cvmSubclassId; }
    public void assignCvmIdentity(String fundRegistrationId, String classRegistrationId, String subclassId) {
        this.cvmFundRegistrationId = fundRegistrationId;
        this.cvmClassRegistrationId = classRegistrationId;
        this.cvmSubclassId = subclassId;
    }
    public String getIssuer() { return issuer; }
    public String getExchange() { return exchange; }
    public LocalDate getMaturityDate() { return maturityDate; }
    public BigDecimal getFuturesPointValue() { return futuresPointValue; }
    public FundType getFundType() { return fundType; }
    public FundDomicile getFundDomicile() { return fundDomicile; }
    public void assignFundDomicile(FundDomicile domicile) {
        boolean fund = assetClass == AssetClass.INVESTMENT_FUND
                || assetClass == AssetClass.ETF || assetClass == AssetClass.REAL_ESTATE_FUND;
        if (fund && domicile == null) throw new IllegalArgumentException("Fund domicile is required");
        if (!fund && domicile != null) throw new IllegalArgumentException("Fund domicile only applies to fund instruments");
        this.fundDomicile = domicile;
    }
    public InstrumentStatus getStatus() { return status; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
}
