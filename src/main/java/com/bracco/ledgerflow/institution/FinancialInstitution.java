package com.bracco.ledgerflow.institution;

import com.github.f4b6a3.uuid.UuidCreator;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

@Entity
@Table(name = "financial_institutions")
public class FinancialInstitution {
    @Id
    @Column(nullable = false, updatable = false)
    private UUID id = UuidCreator.getTimeOrderedEpoch();

    @Column(name = "catalog_key", nullable = false, unique = true, length = 40, updatable = false)
    private String catalogKey;

    @Column(name = "compe_code", unique = true, length = 3)
    private String compeCode;

    @Column(nullable = false, unique = true, length = 8)
    private String ispb;

    @Column(name = "short_name", nullable = false, length = 100)
    private String shortName;

    @Column(nullable = false, length = 180)
    private String name;

    @Column(name = "participates_compe", nullable = false)
    private boolean participatesCompe;

    @Column(name = "catalog_source", nullable = false, length = 20)
    private String catalogSource;

    @Column(name = "source_updated_at")
    private LocalDate sourceUpdatedAt;

    @Column(nullable = false)
    private boolean active = true;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected FinancialInstitution() {}

    public FinancialInstitution(
            String catalogKey, String compeCode, String ispb, String shortName,
            String name, boolean participatesCompe, String catalogSource, LocalDate sourceUpdatedAt) {
        this.catalogKey = catalogKey;
        this.compeCode = compeCode;
        this.ispb = ispb;
        this.shortName = shortName;
        this.name = name;
        this.participatesCompe = participatesCompe;
        this.catalogSource = catalogSource;
        this.sourceUpdatedAt = sourceUpdatedAt;
    }

    @PrePersist
    protected void onCreate() {
        if (createdAt == null) createdAt = Instant.now();
    }

    public UUID getId() { return id; }
    public String getCatalogKey() { return catalogKey; }
    public String getCompeCode() { return compeCode; }
    public String getIspb() { return ispb; }
    public String getShortName() { return shortName; }
    public String getName() { return name; }
    public boolean isParticipatesCompe() { return participatesCompe; }
    public String getCatalogSource() { return catalogSource; }
    public LocalDate getSourceUpdatedAt() { return sourceUpdatedAt; }
    public boolean isActive() { return active; }
}
