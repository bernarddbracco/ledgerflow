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
import java.time.LocalDate;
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

    @Column(name = "nationality_country_code", nullable = false, length = 2)
    private String nationalityCountryCode = "BR";

    @Column(name = "tax_residence_country_code", nullable = false, length = 2)
    private String taxResidenceCountryCode = "BR";

    @Column(name = "tax_residency_status", nullable = false, length = 20)
    private String taxResidencyStatus = "BRAZIL_RESIDENT";

    @Column(name = "foreign_tax_id", length = 80)
    private String foreignTaxId;

    @Column(name = "foreign_tax_id_country_code", length = 2)
    private String foreignTaxIdCountryCode;

    @Column(name = "tax_jurisdiction_status", nullable = false, length = 20)
    private String taxJurisdictionStatus = "NON_FAVORED";

    @Column(name = "non_resident_regime", nullable = false, length = 24)
    private String nonResidentRegime = "NOT_APPLICABLE";

    @Column(name = "brazilian_representative_name", length = 150)
    private String brazilianRepresentativeName;

    @Column(name = "brazilian_custodian_name", length = 150)
    private String brazilianCustodianName;

    @Column(name = "brazilian_settlement_bank_name", length = 150)
    private String brazilianSettlementBankName;

    @Column(name = "brazilian_registration_reference", length = 100)
    private String brazilianRegistrationReference;

    @Column(name = "tax_documentation_reference", length = 1000)
    private String taxDocumentationReference;

    @Column(name = "legal_entity_type", length = 30)
    private String legalEntityType;

    @Column(name = "brazilian_tax_regime", nullable = false, length = 30)
    private String brazilianTaxRegime = "NOT_APPLICABLE";

    @Column(name = "tax_treaty_benefit_claimed", nullable = false)
    private boolean taxTreatyBenefitClaimed;

    @Column(name = "tax_profile_effective_from", nullable = false)
    private LocalDate taxProfileEffectiveFrom = LocalDate.of(1900, 1, 1);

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
            User owner, InvestorType type, String name, String normalizedName,
            String documentNumber, String email, String phone) {
        this(owner, type, name, normalizedName, documentNumber, email, phone,
                "BR", "BR", "BRAZIL_RESIDENT", null, null, "NON_FAVORED",
                "NOT_APPLICABLE", null, null, null, null, null,
                type == InvestorType.INSTITUTIONAL ? "COMPANY" : null,
                "NOT_APPLICABLE", false, LocalDate.of(1900, 1, 1));
    }

    public Investor(
            User owner, InvestorType type, String name, String normalizedName,
            String documentNumber, String email, String phone,
            String nationalityCountryCode, String taxResidenceCountryCode, String taxResidencyStatus,
            String foreignTaxId, String foreignTaxIdCountryCode,
            String taxJurisdictionStatus, String nonResidentRegime,
            String brazilianRepresentativeName, String brazilianCustodianName,
            String brazilianSettlementBankName, String brazilianRegistrationReference,
            String taxDocumentationReference, String legalEntityType, String brazilianTaxRegime,
            boolean taxTreatyBenefitClaimed,
            LocalDate taxProfileEffectiveFrom) {
        this.owner = owner;
        this.type = type;
        this.name = name;
        this.normalizedName = normalizedName;
        this.documentNumber = documentNumber;
        this.email = email;
        this.phone = phone;
        this.nationalityCountryCode = nationalityCountryCode;
        this.taxResidenceCountryCode = taxResidenceCountryCode;
        this.taxResidencyStatus = taxResidencyStatus;
        this.foreignTaxId = foreignTaxId;
        this.foreignTaxIdCountryCode = foreignTaxIdCountryCode;
        this.taxJurisdictionStatus = taxJurisdictionStatus;
        this.nonResidentRegime = nonResidentRegime;
        this.brazilianRepresentativeName = brazilianRepresentativeName;
        this.brazilianCustodianName = brazilianCustodianName;
        this.brazilianSettlementBankName = brazilianSettlementBankName;
        this.brazilianRegistrationReference = brazilianRegistrationReference;
        this.taxDocumentationReference = taxDocumentationReference;
        this.legalEntityType = legalEntityType;
        this.brazilianTaxRegime = brazilianTaxRegime;
        this.taxTreatyBenefitClaimed = taxTreatyBenefitClaimed;
        this.taxProfileEffectiveFrom = taxProfileEffectiveFrom;
        this.status = InvestorStatus.ACTIVE;
    }

    public void updateDetails(
            InvestorType type, String name, String normalizedName,
            String documentNumber, String email, String phone) {
        updateDetails(type, name, normalizedName, documentNumber, email, phone,
                "BR", "BR", "BRAZIL_RESIDENT", null, null, "NON_FAVORED",
                "NOT_APPLICABLE", null, null, null, null, null,
                type == InvestorType.INSTITUTIONAL ? "COMPANY" : null,
                "NOT_APPLICABLE", false, LocalDate.of(1900, 1, 1));
    }

    public void updateDetails(
            InvestorType type, String name, String normalizedName,
            String documentNumber, String email, String phone,
            String nationalityCountryCode, String taxResidenceCountryCode, String taxResidencyStatus,
            String foreignTaxId, String foreignTaxIdCountryCode,
            String taxJurisdictionStatus, String nonResidentRegime,
            String brazilianRepresentativeName, String brazilianCustodianName,
            String brazilianSettlementBankName, String brazilianRegistrationReference,
            String taxDocumentationReference, String legalEntityType, String brazilianTaxRegime,
            boolean taxTreatyBenefitClaimed,
            LocalDate taxProfileEffectiveFrom) {
        if (this.status == InvestorStatus.ARCHIVED) throw new InvestorArchivedException();
        this.type = type;
        this.name = name;
        this.normalizedName = normalizedName;
        this.documentNumber = documentNumber;
        this.email = email;
        this.phone = phone;
        this.nationalityCountryCode = nationalityCountryCode;
        this.taxResidenceCountryCode = taxResidenceCountryCode;
        this.taxResidencyStatus = taxResidencyStatus;
        this.foreignTaxId = foreignTaxId;
        this.foreignTaxIdCountryCode = foreignTaxIdCountryCode;
        this.taxJurisdictionStatus = taxJurisdictionStatus;
        this.nonResidentRegime = nonResidentRegime;
        this.brazilianRepresentativeName = brazilianRepresentativeName;
        this.brazilianCustodianName = brazilianCustodianName;
        this.brazilianSettlementBankName = brazilianSettlementBankName;
        this.brazilianRegistrationReference = brazilianRegistrationReference;
        this.taxDocumentationReference = taxDocumentationReference;
        this.legalEntityType = legalEntityType;
        this.brazilianTaxRegime = brazilianTaxRegime;
        this.taxTreatyBenefitClaimed = taxTreatyBenefitClaimed;
        this.taxProfileEffectiveFrom = taxProfileEffectiveFrom;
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
    public String getNationalityCountryCode() { return nationalityCountryCode; }
    public String getTaxResidenceCountryCode() { return taxResidenceCountryCode; }
    public String getTaxResidencyStatus() { return taxResidencyStatus; }
    public String getForeignTaxId() { return foreignTaxId; }
    public String getForeignTaxIdCountryCode() { return foreignTaxIdCountryCode; }
    public String getTaxJurisdictionStatus() { return taxJurisdictionStatus; }
    public String getNonResidentRegime() { return nonResidentRegime; }
    public String getBrazilianRepresentativeName() { return brazilianRepresentativeName; }
    public String getBrazilianCustodianName() { return brazilianCustodianName; }
    public String getBrazilianSettlementBankName() { return brazilianSettlementBankName; }
    public String getBrazilianRegistrationReference() { return brazilianRegistrationReference; }
    public String getTaxDocumentationReference() { return taxDocumentationReference; }
    public String getLegalEntityType() { return legalEntityType; }
    public String getBrazilianTaxRegime() { return brazilianTaxRegime; }
    public boolean isTaxTreatyBenefitClaimed() { return taxTreatyBenefitClaimed; }
    public LocalDate getTaxProfileEffectiveFrom() { return taxProfileEffectiveFrom; }
    public InvestorStatus getStatus() { return status; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
}
