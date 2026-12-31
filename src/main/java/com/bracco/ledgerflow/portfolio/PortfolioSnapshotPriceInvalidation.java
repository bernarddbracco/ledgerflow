package com.bracco.ledgerflow.portfolio;

import com.github.f4b6a3.uuid.UuidCreator;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/** Pending owner-scoped recalculation marker for a changed historical price. */
@Entity
@Table(name = "portfolio_snapshot_price_invalidations",
        uniqueConstraints = @UniqueConstraint(name = "uk_snapshot_price_invalidation_scope",
                columnNames = {"owner_id", "portfolio_id", "instrument_id"}))
public class PortfolioSnapshotPriceInvalidation {
    @Id
    @Column(nullable = false, updatable = false)
    private UUID id = UuidCreator.getTimeOrderedEpoch();

    @Column(name = "owner_id", nullable = false, updatable = false)
    private UUID ownerId;

    @Column(name = "portfolio_id", nullable = false, updatable = false)
    private UUID portfolioId;

    @Column(name = "instrument_id", nullable = false, updatable = false)
    private UUID instrumentId;

    @Column(name = "earliest_reference_date", nullable = false)
    private LocalDate earliestReferenceDate;

    @Column(name = "latest_price_reference_date", nullable = false)
    private LocalDate latestPriceReferenceDate;

    @Column(name = "source_price_id")
    private UUID sourcePriceId;

    @Column(name = "price_source", nullable = false, length = 40)
    private String priceSource;

    @Column(nullable = false, length = 500)
    private String reason;

    @Column(nullable = false, length = 16)
    private String status = "PENDING";

    @Column(name = "recalculation_run_id")
    private UUID recalculationRunId;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected PortfolioSnapshotPriceInvalidation() {
    }

    public PortfolioSnapshotPriceInvalidation(UUID ownerId, UUID portfolioId, UUID instrumentId,
            LocalDate affectedSnapshotDate, LocalDate priceReferenceDate, UUID sourcePriceId,
            String priceSource, String reason) {
        if (ownerId == null || portfolioId == null || instrumentId == null
                || affectedSnapshotDate == null || priceReferenceDate == null
                || priceSource == null || priceSource.isBlank()
                || reason == null || reason.isBlank()) {
            throw new IllegalArgumentException("Snapshot price invalidation details are required");
        }
        this.ownerId = ownerId;
        this.portfolioId = portfolioId;
        this.instrumentId = instrumentId;
        this.earliestReferenceDate = affectedSnapshotDate;
        this.latestPriceReferenceDate = priceReferenceDate;
        this.sourcePriceId = sourcePriceId;
        this.priceSource = priceSource.trim();
        this.reason = reason.trim();
    }

    public void mergeChange(LocalDate affectedSnapshotDate, LocalDate priceReferenceDate,
            UUID changedPriceId, String source, String changeReason) {
        if (!"PENDING".equals(status)) {
            status = "PENDING";
            recalculationRunId = null;
        }
        if (affectedSnapshotDate.isBefore(earliestReferenceDate)) {
            earliestReferenceDate = affectedSnapshotDate;
        }
        if (priceReferenceDate.isAfter(latestPriceReferenceDate)) {
            latestPriceReferenceDate = priceReferenceDate;
        }
        sourcePriceId = changedPriceId;
        priceSource = source;
        reason = changeReason;
    }

    public void complete(UUID runId) {
        if (runId == null) throw new IllegalArgumentException("Recalculation run is required");
        status = "COMPLETED";
        recalculationRunId = runId;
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
    public UUID getOwnerId() { return ownerId; }
    public UUID getPortfolioId() { return portfolioId; }
    public UUID getInstrumentId() { return instrumentId; }
    public LocalDate getEarliestReferenceDate() { return earliestReferenceDate; }
    public LocalDate getLatestPriceReferenceDate() { return latestPriceReferenceDate; }
    public UUID getSourcePriceId() { return sourcePriceId; }
    public String getPriceSource() { return priceSource; }
    public String getReason() { return reason; }
    public String getStatus() { return status; }
    public UUID getRecalculationRunId() { return recalculationRunId; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
}
