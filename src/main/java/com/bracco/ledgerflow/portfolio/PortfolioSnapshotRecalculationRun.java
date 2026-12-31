package com.bracco.ledgerflow.portfolio;

import com.github.f4b6a3.uuid.UuidCreator;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "portfolio_snapshot_recalculation_runs")
public class PortfolioSnapshotRecalculationRun {
    @Id
    @Column(nullable = false, updatable = false)
    private UUID id = UuidCreator.getTimeOrderedEpoch();

    @Column(name = "owner_id", nullable = false, updatable = false)
    private UUID ownerId;

    @Column(name = "portfolio_id")
    private UUID portfolioId;

    @Column(name = "reference_date_from", nullable = false, updatable = false)
    private LocalDate referenceDateFrom;

    @Column(name = "reference_date_to", nullable = false, updatable = false)
    private LocalDate referenceDateTo;

    @Column(nullable = false, length = 500, updatable = false)
    private String reason;

    @Enumerated(EnumType.STRING)
    @Column(name = "trigger_type", nullable = false, length = 32, updatable = false)
    private PortfolioSnapshotTriggerType triggerType;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private PortfolioSnapshotRecalculationStatus status = PortfolioSnapshotRecalculationStatus.PENDING;

    @Column(name = "started_at")
    private Instant startedAt;

    @Column(name = "completed_at")
    private Instant completedAt;

    @Column(name = "requested_by", updatable = false)
    private UUID requestedBy;

    @Column(name = "affected_positions_count", nullable = false)
    private int affectedPositionsCount;

    @Column(name = "created_versions_count", nullable = false)
    private int createdVersionsCount;

    @Column(name = "error_details", columnDefinition = "text")
    private String errorDetails;

    @Column(name = "calculation_version", nullable = false, updatable = false)
    private int calculationVersion = 1;

    @Column(name = "idempotency_key", length = 128, updatable = false)
    private String idempotencyKey;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "source_watermark", nullable = false, columnDefinition = "jsonb", updatable = false)
    private Map<String, Object> sourceWatermark = new LinkedHashMap<>();

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected PortfolioSnapshotRecalculationRun() {
    }

    public PortfolioSnapshotRecalculationRun(
            UUID ownerId,
            UUID portfolioId,
            LocalDate referenceDateFrom,
            LocalDate referenceDateTo,
            String reason,
            PortfolioSnapshotTriggerType triggerType,
            UUID requestedBy,
            int calculationVersion,
            String idempotencyKey,
            Map<String, Object> sourceWatermark) {
        if (ownerId == null || referenceDateFrom == null || referenceDateTo == null
                || referenceDateFrom.isAfter(referenceDateTo) || reason == null || reason.isBlank()
                || triggerType == null || calculationVersion <= 0) {
            throw new IllegalArgumentException("Snapshot recalculation run details are invalid");
        }
        this.ownerId = ownerId;
        this.portfolioId = portfolioId;
        this.referenceDateFrom = referenceDateFrom;
        this.referenceDateTo = referenceDateTo;
        this.reason = reason.trim();
        this.triggerType = triggerType;
        this.requestedBy = requestedBy;
        this.calculationVersion = calculationVersion;
        this.idempotencyKey = idempotencyKey;
        this.sourceWatermark = sourceWatermark == null
                ? new LinkedHashMap<>() : new LinkedHashMap<>(sourceWatermark);
    }

    public void start() {
        if (status != PortfolioSnapshotRecalculationStatus.PENDING) {
            throw new IllegalStateException("Only pending snapshot recalculation runs can start");
        }
        status = PortfolioSnapshotRecalculationStatus.RUNNING;
        startedAt = Instant.now();
    }

    public void updateProgress(int affectedPositions, int createdVersions) {
        if (status != PortfolioSnapshotRecalculationStatus.RUNNING
                || affectedPositions < 0 || createdVersions < 0) {
            throw new IllegalStateException("Snapshot recalculation progress is invalid");
        }
        affectedPositionsCount = affectedPositions;
        createdVersionsCount = createdVersions;
    }

    public void complete(int affectedPositions, int createdVersions) {
        if (status != PortfolioSnapshotRecalculationStatus.RUNNING
                || affectedPositions < 0 || createdVersions < 0) {
            throw new IllegalStateException("Only running snapshot recalculation runs can complete");
        }
        affectedPositionsCount = affectedPositions;
        createdVersionsCount = createdVersions;
        status = PortfolioSnapshotRecalculationStatus.COMPLETED;
        completedAt = Instant.now();
        errorDetails = null;
    }

    public void fail(String details) {
        if (status != PortfolioSnapshotRecalculationStatus.RUNNING
                && status != PortfolioSnapshotRecalculationStatus.PENDING) {
            throw new IllegalStateException("Only pending or running snapshot recalculation runs can fail");
        }
        if (details == null || details.isBlank()) {
            throw new IllegalArgumentException("Failure details are required");
        }
        status = PortfolioSnapshotRecalculationStatus.FAILED;
        completedAt = Instant.now();
        errorDetails = details.trim();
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
    public LocalDate getReferenceDateFrom() { return referenceDateFrom; }
    public LocalDate getReferenceDateTo() { return referenceDateTo; }
    public String getReason() { return reason; }
    public PortfolioSnapshotTriggerType getTriggerType() { return triggerType; }
    public PortfolioSnapshotRecalculationStatus getStatus() { return status; }
    public Instant getStartedAt() { return startedAt; }
    public Instant getCompletedAt() { return completedAt; }
    public UUID getRequestedBy() { return requestedBy; }
    public int getAffectedPositionsCount() { return affectedPositionsCount; }
    public int getCreatedVersionsCount() { return createdVersionsCount; }
    public String getErrorDetails() { return errorDetails; }
    public int getCalculationVersion() { return calculationVersion; }
    public String getIdempotencyKey() { return idempotencyKey; }
    public Map<String, Object> getSourceWatermark() { return Map.copyOf(sourceWatermark); }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
}
