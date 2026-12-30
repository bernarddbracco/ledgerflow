package com.bracco.ledgerflow.smartimport;

import com.bracco.ledgerflow.portfolio.Portfolio;
import com.bracco.ledgerflow.user.User;
import com.github.f4b6a3.uuid.UuidCreator;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "smart_import_jobs")
public class SmartImportJob {

    @Id
    @Column(nullable = false, updatable = false)
    private UUID id = UuidCreator.getTimeOrderedEpoch();

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "owner_id", nullable = false, updatable = false)
    private User owner;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "portfolio_id", nullable = false, updatable = false)
    private Portfolio portfolio;

    @Column(name = "original_filename", nullable = false, length = 255)
    private String originalFilename;

    @Column(name = "source_file_sha256", nullable = false, length = 64, updatable = false)
    private String sourceFileSha256;

    @Column(name = "extraction_id", nullable = false, updatable = false)
    private UUID extractionId;

    @Column(name = "model", nullable = false, length = 100)
    private String model;

    @Column(name = "document_type", nullable = false, length = 40)
    private String documentType;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 24)
    private SmartImportJobStatus status = SmartImportJobStatus.ANALYZED;

    @Column(name = "position_count", nullable = false)
    private int positionCount;

    @Column(name = "transaction_count", nullable = false)
    private int transactionCount;

    @Column(name = "cash_movement_count", nullable = false)
    private int cashMovementCount;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "extraction_payload", nullable = false, columnDefinition = "jsonb")
    private Map<String, Object> extractionPayload;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();

    protected SmartImportJob() {}

    public SmartImportJob(
            User owner,
            Portfolio portfolio,
            String originalFilename,
            String sourceFileSha256,
            UUID extractionId,
            String model,
            String documentType,
            int positionCount,
            int transactionCount,
            int cashMovementCount,
            Map<String, Object> extractionPayload) {
        this.owner = owner;
        this.portfolio = portfolio;
        this.originalFilename = originalFilename;
        this.sourceFileSha256 = sourceFileSha256;
        this.extractionId = extractionId;
        this.model = model;
        this.documentType = documentType;
        this.positionCount = positionCount;
        this.transactionCount = transactionCount;
        this.cashMovementCount = cashMovementCount;
        this.extractionPayload = new java.util.LinkedHashMap<>(extractionPayload);
    }

    @PreUpdate
    protected void onUpdate() {
        this.updatedAt = Instant.now();
    }

    public UUID getId() { return id; }
    public User getOwner() { return owner; }
    public Portfolio getPortfolio() { return portfolio; }
    public String getOriginalFilename() { return originalFilename; }
    public String getSourceFileSha256() { return sourceFileSha256; }
    public UUID getExtractionId() { return extractionId; }
    public String getModel() { return model; }
    public String getDocumentType() { return documentType; }
    public SmartImportJobStatus getStatus() { return status; }
    public int getPositionCount() { return positionCount; }
    public int getTransactionCount() { return transactionCount; }
    public int getCashMovementCount() { return cashMovementCount; }
    public Map<String, Object> getExtractionPayload() { return extractionPayload; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
}
