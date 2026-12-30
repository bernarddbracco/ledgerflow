package com.bracco.ledgerflow.marketdata.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import java.time.Instant;
import java.time.Duration;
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

    @Column(name = "storage_bucket", length = 100)
    private String storageBucket;

    @Column(name = "storage_object_name", length = 500)
    private String storageObjectName;

    @Column(name = "storage_generation")
    private Long storageGeneration;

    @Column(name = "storage_crc32c", length = 100)
    private String storageCrc32c;

    @Column(name = "file_name", length = 255)
    private String fileName;

    @Column(name = "file_content_type", length = 100)
    private String fileContentType;

    @Column(name = "file_size_bytes")
    private Long fileSizeBytes;

    @Column(name = "processing_lease_until")
    private Instant processingLeaseUntil;

    protected MarketDataImportRun() {}

    public MarketDataImportRun(String providerCode, String importType, Map<String, Object> parameters, String requestedBy) {
        this(providerCode, importType, parameters, requestedBy, "RUNNING");
    }

    public MarketDataImportRun(String providerCode, String importType, Map<String, Object> parameters,
            String requestedBy, String initialStatus) {
        this(UUID.randomUUID(), providerCode, importType, parameters, requestedBy, initialStatus);
    }

    public MarketDataImportRun(UUID id, String providerCode, String importType, Map<String, Object> parameters,
            String requestedBy, String initialStatus) {
        this.id = id;
        this.providerCode = providerCode;
        this.importType = importType;
        this.parameters = parameters == null ? Map.of() : Map.copyOf(parameters);
        this.requestedBy = requestedBy;
        this.status = initialStatus;
    }

    @PrePersist
    void onCreate() {
        if (startedAt == null) startedAt = Instant.now();
    }

    public void configureUpload(String bucket, String objectName, String originalFileName,
            String contentType, long sizeBytes) {
        this.storageBucket = bucket;
        this.storageObjectName = objectName;
        this.fileName = originalFileName;
        this.fileContentType = contentType;
        this.fileSizeBytes = sizeBytes;
    }

    public void markQueued(long generation, String crc32c, long actualSize, String actualContentType) {
        if (!"UPLOADING".equals(status) && !"QUEUED".equals(status)) {
            throw new IllegalStateException("COTAHIST import run is not awaiting upload completion");
        }
        if (this.fileSizeBytes != null && this.fileSizeBytes != actualSize) {
            throw new IllegalArgumentException("Uploaded COTAHIST file size does not match the upload request");
        }
        if (this.fileContentType != null && !this.fileContentType.equals(actualContentType)) {
            throw new IllegalArgumentException("Uploaded COTAHIST content type does not match the upload request");
        }
        this.storageGeneration = generation;
        this.storageCrc32c = crc32c;
        this.fileSizeBytes = actualSize;
        this.status = "QUEUED";
    }

    public void complete(long received, long inserted, long updated, long skipped, long failed) {
        this.recordsReceived = received;
        this.recordsInserted = inserted;
        this.recordsUpdated = updated;
        this.recordsSkipped = skipped;
        this.recordsFailed = failed;
        this.finishedAt = Instant.now();
        this.processingLeaseUntil = null;
        this.status = failed > 0 ? (inserted + updated > 0 ? "PARTIAL" : "FAILED") : "SUCCEEDED";
    }

    public void updateProgress(long received, long inserted, long updated, long skipped, long failed) {
        if (!"RUNNING".equals(status)) return;
        this.recordsReceived = received;
        this.recordsInserted = inserted;
        this.recordsUpdated = updated;
        this.recordsSkipped = skipped;
        this.recordsFailed = failed;
        this.processingLeaseUntil = Instant.now().plus(Duration.ofMinutes(20));
    }

    public void fail(String summary) {
        this.errorSummary = summary == null ? "Unknown import failure"
                : summary.substring(0, Math.min(summary.length(), 2000));
        this.finishedAt = Instant.now();
        this.processingLeaseUntil = null;
        this.status = "FAILED";
    }

    public boolean isTerminal() {
        return "SUCCEEDED".equals(status) || "PARTIAL".equals(status)
                || "FAILED".equals(status) || "CANCELLED".equals(status);
    }

    public UUID getId() { return id; }
    public String getProviderCode() { return providerCode; }
    public String getImportType() { return importType; }
    public String getStatus() { return status; }
    public Instant getStartedAt() { return startedAt; }
    public Instant getFinishedAt() { return finishedAt; }
    public long getRecordsReceived() { return recordsReceived; }
    public long getRecordsInserted() { return recordsInserted; }
    public long getRecordsUpdated() { return recordsUpdated; }
    public long getRecordsSkipped() { return recordsSkipped; }
    public long getRecordsFailed() { return recordsFailed; }
    public String getErrorSummary() { return errorSummary; }
    public String getStorageBucket() { return storageBucket; }
    public String getStorageObjectName() { return storageObjectName; }
    public Long getStorageGeneration() { return storageGeneration; }
    public String getStorageCrc32c() { return storageCrc32c; }
    public String getFileName() { return fileName; }
    public String getFileContentType() { return fileContentType; }
    public Long getFileSizeBytes() { return fileSizeBytes; }
    public Instant getProcessingLeaseUntil() { return processingLeaseUntil; }
}
