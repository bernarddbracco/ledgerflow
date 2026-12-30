package com.bracco.ledgerflow.instrument;

import java.util.Locale;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Demand-driven onboarding of a single official CVM fund, class or subclass record.
 * Registration IDs, not CNPJ, define the identity of the selected CVM entity.
 */
@Service
public class CvmInstrumentIdentityService {

    private final InstrumentService instruments;
    private final InvestmentInstrumentRepository repository;
    private final InstrumentIdentifierRepository identifiers;

    public CvmInstrumentIdentityService(InstrumentService instruments,
            InvestmentInstrumentRepository repository, InstrumentIdentifierRepository identifiers) {
        this.instruments = instruments;
        this.repository = repository;
        this.identifiers = identifiers;
    }

    @Transactional
    public InvestmentInstrument onboard(String entityType, String entityId, String parentId,
            String parentFundId, String cnpj, String name) {
        String type = required(entityType, "CVM entity type").toUpperCase(Locale.ROOT);
        String id = required(entityId, "CVM registration ID");
        String normalizedCnpj = cnpj == null ? "" : cnpj.replaceAll("\\D", "");
        if (!normalizedCnpj.matches("[0-9]{14}")) {
            throw new IllegalArgumentException("A valid 14-digit CNPJ is required for CVM onboarding");
        }
        if (name == null || name.isBlank() || name.trim().length() > 150) {
            throw new IllegalArgumentException("The CVM entity name must contain between 1 and 150 characters");
        }

        InstrumentIdentifier.Kind kind;
        String codePrefix;
        String fundId = null;
        String classId = null;
        String subclassId = null;
        switch (type) {
            case "FUND" -> {
                kind = InstrumentIdentifier.Kind.CVM_FUND_REGISTRATION;
                codePrefix = "CVM-F-";
                fundId = id;
            }
            case "CLASS" -> {
                if (parentId == null || parentId.isBlank()) {
                    throw new IllegalArgumentException("CVM class must reference its official fund registration ID");
                }
                kind = InstrumentIdentifier.Kind.CVM_CLASS_REGISTRATION;
                codePrefix = "CVM-C-";
                classId = id;
                fundId = parentId;
            }
            case "SUBCLASS" -> {
                if (parentId == null || parentId.isBlank() || parentFundId == null || parentFundId.isBlank()) {
                    throw new IllegalArgumentException("CVM subclass must reference its official class and fund registration IDs");
                }
                kind = InstrumentIdentifier.Kind.CVM_SUBCLASS;
                codePrefix = "CVM-S-";
                subclassId = id;
                classId = parentId;
                fundId = parentFundId;
            }
            default -> throw new IllegalArgumentException("Unsupported CVM entity type: " + type);
        }

        var existingIdentifier = identifiers.findByKindAndNormalizedValue(kind, id.toUpperCase(Locale.ROOT));
        if (existingIdentifier.isPresent()) {
            return repository.findById(existingIdentifier.get().getInstrumentId())
                    .orElseThrow(() -> new IllegalStateException("CVM identifier references a missing instrument"));
        }

        String safeId = id.toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9._+-]", "-");
        String code = codePrefix + safeId;
        if (code.length() > 40 || !safeId.equals(id.toUpperCase(Locale.ROOT))) {
            String stableSuffix = java.util.UUID.nameUUIDFromBytes(
                    (type + ":" + id).getBytes(java.nio.charset.StandardCharsets.UTF_8))
                    .toString().replace("-", "");
            code = codePrefix + stableSuffix.substring(0, 32);
        }
        InvestmentInstrument instrument = instruments.create(code, name.trim(),
                AssetClass.INVESTMENT_FUND, "BRL", null, null, "CVM", null,
                null, FundType.OTHER);
        instrument.assignCvmCnpj(normalizedCnpj);
        instrument.assignCvmIdentity(fundId, classId, subclassId);
        InvestmentInstrument saved = repository.saveAndFlush(instrument);
        instruments.registerOfficialIdentifier(saved.getId(), kind, id);
        return saved;
    }

    private String required(String value, String field) {
        if (value == null || value.isBlank()) throw new IllegalArgumentException(field + " is required");
        return value.trim();
    }
}
