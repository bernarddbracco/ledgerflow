package com.bracco.ledgerflow.portfolio;

import com.bracco.ledgerflow.user.User;
import com.bracco.ledgerflow.investor.Investor;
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
import jakarta.persistence.UniqueConstraint;
import java.time.Instant;
import com.bracco.ledgerflow.investment.LotAllocationMethod;
import java.util.UUID;

@Entity
@Table(
        name = "portfolios",
        uniqueConstraints = @UniqueConstraint(
                name = "uk_portfolios_owner_name",
                columnNames = {"owner_id", "normalized_name"}
        )
)
public class Portfolio {

    @Id
    @Column(nullable = false, updatable = false)
    private UUID id = UuidCreator.getTimeOrderedEpoch();

    @Column(nullable = false, length = 120)
    private String name;

    @Column(name = "normalized_name", nullable = false, length = 120)
    private String normalizedName;

    @Column(length = 500)
    private String description;

    @Column(name = "base_currency", nullable = false, length = 3)
    private String baseCurrency;

    @Column(name = "country_code", length = 2)
    private String countryCode;

    @Enumerated(EnumType.STRING)
    @Column(name = "default_lot_allocation_method", nullable = false, length = 20)
    private LotAllocationMethod defaultLotAllocationMethod = LotAllocationMethod.FIFO;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private PortfolioStatus status = PortfolioStatus.ACTIVE;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "owner_id", nullable = false, updatable = false)
    private User owner;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "investor_id")
    private Investor investor;

    @Column(nullable = false, updatable = false)
    private Instant createdAt;

    @Column(nullable = false)
    private Instant updatedAt;

    protected Portfolio() {
    }

    public Portfolio(String name, String normalizedName, String description, String baseCurrency, User owner) {
        this(name, normalizedName, description, baseCurrency, null, owner, null);
    }

    public Portfolio(
            String name,
            String normalizedName,
            String description,
            String baseCurrency,
            User owner,
            Investor investor) {
        this(name, normalizedName, description, baseCurrency, null, owner, investor);
    }

    public Portfolio(String name, String normalizedName, String description, String baseCurrency,
            String countryCode, User owner, Investor investor) {
        this.name = name;
        this.normalizedName = normalizedName;
        this.description = description;
        this.baseCurrency = baseCurrency;
        this.countryCode = countryCode;
        this.owner = owner;
        this.investor = investor;
        this.status = PortfolioStatus.ACTIVE;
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
            String name, String normalizedName, String description, String baseCurrency,
            String countryCode, Investor investor) {
        if (this.status == PortfolioStatus.ARCHIVED) {
            throw new PortfolioArchivedException();
        }
        this.name = name;
        this.normalizedName = normalizedName;
        this.description = description;
        this.baseCurrency = baseCurrency;
        this.countryCode = countryCode;
        this.investor = investor;
    }

    public void updateCountryCode(String countryCode) {
        if (this.status == PortfolioStatus.ARCHIVED) throw new PortfolioArchivedException();
        this.countryCode = countryCode;
    }

    public void archive() {
        this.status = PortfolioStatus.ARCHIVED;
    }

    public UUID getId() { return id; }
    public String getName() { return name; }
    public String getNormalizedName() { return normalizedName; }
    public String getDescription() { return description; }
    public String getBaseCurrency() { return baseCurrency; }
    public String getCountryCode() { return countryCode; }
    public PortfolioStatus getStatus() { return status; }
    public LotAllocationMethod getDefaultLotAllocationMethod() { return defaultLotAllocationMethod; }
    public User getOwner() { return owner; }
    public Investor getInvestor() { return investor; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
}
