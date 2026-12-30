package com.bracco.ledgerflow.issuer;

import com.github.f4b6a3.uuid.UuidCreator;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.Locale;
import java.util.UUID;

@Entity
@Table(name = "issuers")
public class Issuer {
    @Id
    @Column(nullable = false, updatable = false)
    private UUID id = UuidCreator.getTimeOrderedEpoch();

    @Column(nullable = false, unique = true, length = 40, updatable = false)
    private String code;

    @Column(nullable = false, length = 150)
    private String name;

    @Column(name = "normalized_name", nullable = false, unique = true, length = 150)
    private String normalizedName;

    @Column(name = "is_federal", nullable = false)
    private boolean federal;

    @Column(name = "country_code", length = 2)
    private String countryCode;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected Issuer() {}

    public Issuer(String code, String name, boolean federal, String countryCode) {
        this.code = normalizeCode(code);
        this.name = normalizeName(name);
        this.normalizedName = this.name.toLowerCase(Locale.ROOT);
        this.federal = federal;
        this.countryCode = countryCode == null || countryCode.isBlank() ? null : countryCode.trim().toUpperCase(Locale.ROOT);
    }

    @PrePersist
    void onCreate() { Instant now = Instant.now(); createdAt = now; updatedAt = now; }

    @PreUpdate
    void onUpdate() { updatedAt = Instant.now(); }

    private static String normalizeCode(String value) {
        if (value == null || value.isBlank()) throw new IllegalArgumentException("Issuer code is required");
        return value.trim().toUpperCase(Locale.ROOT);
    }

    private static String normalizeName(String value) {
        if (value == null || value.isBlank()) throw new IllegalArgumentException("Issuer name is required");
        String result = value.trim().replaceAll("\\s+", " ");
        if (result.length() > 150) throw new IllegalArgumentException("Issuer name cannot exceed 150 characters");
        return result;
    }

    public UUID getId() { return id; }
    public String getCode() { return code; }
    public String getName() { return name; }
    public boolean isFederal() { return federal; }
    public String getCountryCode() { return countryCode; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
}