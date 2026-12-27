package com.bracco.ledgerflow.investor;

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
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(
        name = "investors",
        uniqueConstraints = {
                @UniqueConstraint(
                        name = "uk_investors_owner_normalized_name",
                        columnNames = {"owner_id", "normalized_name"}
                ),
                @UniqueConstraint(
                        name = "uk_investors_owner_document",
                        columnNames = {"owner_id", "document_number"}
                )
        }
)
public class Investor {

    @Id
    @Column(nullable = false, updatable = false)
    private UUID id = UuidCreator.getTimeOrderedEpoch();

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "owner_id", nullable = false, updatable = false)
    private User owner;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private InvestorType type;

    @Column(nullable = false, length = 150)
    private String name;

    @Column(name = "normalized_name", nullable = false, length = 150)
    private String normalizedName;

    @Column(name = "document_number", length = 14)
    private String documentNumber;

    @Column(length = 254)
    private String email;

    @Column(length = 30)
    private String phone;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private InvestorStatus status = InvestorStatus.ACTIVE;

    @Column(nullable = false, updatable = false)
    private Instant createdAt;

    @Column(nullable = false)
    private Instant updatedAt;

    protected Investor() {
    }

    public Investor(
            User owner,
            InvestorType type,
            String name,
            String normalizedName,
            String documentNumber,
            String email,
            String phone) {
        this.owner = owner;
        this.type = type;
        this.name = name;
        this.normalizedName = normalizedName;
        this.documentNumber = documentNumber;
        this.email = email;
        this.phone = phone;
        this.status = InvestorStatus.ACTIVE;
    }

    public void updateDetails(
            InvestorType type,
            String name,
            String normalizedName,
            String documentNumber,
            String email,
            String phone) {
        if (this.status == InvestorStatus.ARCHIVED) {
            throw new InvestorArchivedException();
        }
        this.type = type;
        this.name = name;
        this.normalizedName = normalizedName;
        this.documentNumber = documentNumber;
        this.email = email;
        this.phone = phone;
    }

    public void archive() {
        this.status = InvestorStatus.ARCHIVED;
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

    public UUID getId() { return id; }
    public User getOwner() { return owner; }
    public InvestorType getType() { return type; }
    public String getName() { return name; }
    public String getNormalizedName() { return normalizedName; }
    public String getDocumentNumber() { return documentNumber; }
    public String getEmail() { return email; }
    public String getPhone() { return phone; }
    public InvestorStatus getStatus() { return status; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
}
