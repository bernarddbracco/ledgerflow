package com.bracco.ledgerflow.instrument;

import com.github.f4b6a3.uuid.UuidCreator;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "portfolio_instrument_aliases", uniqueConstraints = @UniqueConstraint(
        name = "uk_portfolio_instrument_alias", columnNames = {"portfolio_id", "instrument_id"}))
public class PortfolioInstrumentAlias {

    @Id
    private UUID id = UuidCreator.getTimeOrderedEpoch();
    @Column(name = "portfolio_id", nullable = false, updatable = false)
    private UUID portfolioId;
    @Column(name = "instrument_id", nullable = false, updatable = false)
    private UUID instrumentId;
    @Column(nullable = false, length = 150)
    private String alias;
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected PortfolioInstrumentAlias() {}

    public PortfolioInstrumentAlias(UUID portfolioId, UUID instrumentId, String alias, Instant now) {
        this.portfolioId = java.util.Objects.requireNonNull(portfolioId);
        this.instrumentId = java.util.Objects.requireNonNull(instrumentId);
        this.createdAt = java.util.Objects.requireNonNull(now);
        rename(alias, now);
    }

    public void rename(String alias, Instant now) {
        if (alias == null || alias.isBlank() || alias.trim().length() > 150) {
            throw new IllegalArgumentException("Alias must contain 1 to 150 characters");
        }
        this.alias = alias.trim();
        this.updatedAt = java.util.Objects.requireNonNull(now);
    }

    public UUID getId() { return id; }
    public UUID getPortfolioId() { return portfolioId; }
    public UUID getInstrumentId() { return instrumentId; }
    public String getAlias() { return alias; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
}
