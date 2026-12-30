package com.bracco.ledgerflow.marketdata.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import java.time.Instant;
import java.util.UUID;
import java.util.Map;

@Entity
@Table(name = "market_data_import_runs")
public class MarketDataImportRun {
    @Id
    @Column(nullable = false, updatable = false)
    private UUID id;

    @Column(name = "provider_code", nullable = false, length = 50)
    private String providerCode;

    @Column(name = "import_type", nullable = false, length = 60)
    private String importType;

    @Column(nullable = false, length = 30)
    private String status;

    @Column(name = "started_at", nullable = false, updatable = false)
    private Instant startedAt;

    @Column(name = "finished_at")
    private Instant finishedAt;

    @Column(name = "last_heartbeat_at", nullable = false)
    private Instant lastHeartbeatAt;

    @Column(name = "records_received", nullable = false)
    private long recordsReceived;

    @Column(name = "records_inserted", nullable = false)
    private long recordsInserted;

    @Column(name = "records_updated", nullable = false)
    private long recordsUpdated;

    @Column(name = "records_skipped", nullable = false)
    private long recordsSkipped;

    @Column(name = "records_failed", nullable = false)
    private long recordsFailed;

    @Column(name = "error_summary", length = 2000)
    private String errorSummary;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "parameters", nullable = false, columnDefinition = "jsonb")
    private Map<String, Object> parameters = Map.of();

    @Column(name = "requested_by", length = 150)
    private String requestedBy;

    protected MarketDataImportRun() {}

    public MarketDataImportRun(String providerCode, String importType, Map<String, Object> parameters, String requestedBy) {
        this.id = UUID.randomUUID();
        this.providerCode = providerCode;
        this.importType = importType;
        this.parameters = parameters == null ? Map.of() : Map.copyOf(parameters);
        this.requestedBy = requestedBy;
        this.status = "RUNNING";
    }

    @PrePersist
    void onCreate() {
        if (startedAt == null) startedAt = Instant.now();
        if (lastHeartbeatAt == null) lastHeartbeatAt = startedAt;
    }

    public void complete(long received, long inserted, long updated, long skipped, long failed) {
        complete(received, inserted, updated, skipped, failed, null);
    }

    public void complete(long received, long inserted, long updated, long skipped, long failed,
            String failureSummary) {
        this.recordsReceived = received;
        this.recordsInserted = inserted;
        this.recordsUpdated = updated;
        this.recordsSkipped = skipped;
        this.recordsFailed = failed;
        if (failureSummary != null && !failureSummary.isBlank()) {
            this.errorSummary = failureSummary.substring(0, Math.min(failureSummary.length(), 2000));
        }
        this.finishedAt = Instant.now();
        this.status = failed > 0 ? (inserted + updated > 0 ? "PARTIAL" : "FAILED") : "SUCCEEDED";
    }

    public void updateProgress(long received, long inserted, long updated, long skipped, long failed) {
        if (!"RUNNING".equals(status)) return;
        this.recordsReceived = received;
        this.recordsInserted = inserted;
        this.recordsUpdated = updated;
        this.recordsSkipped = skipped;
        this.recordsFailed = failed;
        this.lastHeartbeatAt = Instant.now();
    }

    public void fail(String summary) {
        if (!"RUNNING".equals(this.status)) return;
        this.errorSummary = summary == null || summary.isBlank() ? "Unknown import failure"
                : summary.substring(0, Math.min(summary.length(), 2000));
        this.finishedAt = Instant.now();
        this.status = "FAILED";
    }

    public UUID getId() { return id; }
    public String getProviderCode() { return providerCode; }
    public String getImportType() { return importType; }
    public String getStatus() { return status; }
    public Instant getStartedAt() { return startedAt; }
    public Instant getFinishedAt() { return finishedAt; }
    public Instant getLastHeartbeatAt() { return lastHeartbeatAt; }
    public long getRecordsReceived() { return recordsReceived; }
    public long getRecordsInserted() { return recordsInserted; }
    public long getRecordsUpdated() { return recordsUpdated; }
    public long getRecordsSkipped() { return recordsSkipped; }
    public long getRecordsFailed() { return recordsFailed; }
    public String getErrorSummary() { return errorSummary; }
}
