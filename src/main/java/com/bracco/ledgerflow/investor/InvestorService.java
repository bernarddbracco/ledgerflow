package com.bracco.ledgerflow.investor;

import com.bracco.ledgerflow.user.User;
import java.text.Normalizer;
import java.util.List;
import java.time.LocalDate;
import java.util.Locale;
import java.util.UUID;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class InvestorService {

    private final InvestorRepository investorRepository;

    public InvestorService(InvestorRepository investorRepository) {
        this.investorRepository = investorRepository;
    }

    @Transactional
    public Investor create(InvestorType type, String name, String documentNumber,
            String email, String phone, User owner) {
        return create(type, name, documentNumber, email, phone, "BR", "BR", "BRAZIL_RESIDENT",
                null, null, "NON_FAVORED", "NOT_APPLICABLE",
                null, null, null, null, null,
                type == InvestorType.INSTITUTIONAL ? "COMPANY" : null,
                "NOT_APPLICABLE", false, LocalDate.now(), owner);
    }

    @Transactional
    public Investor create(InvestorType type, String name, String documentNumber,
            String email, String phone, String nationalityCountryCode, String taxResidenceCountryCode,
            String taxResidencyStatus, String foreignTaxId, String foreignTaxIdCountryCode,
            String taxJurisdictionStatus, String nonResidentRegime,
            String brazilianRepresentativeName, String brazilianCustodianName,
            String brazilianSettlementBankName, String brazilianRegistrationReference,
            String taxDocumentationReference, String legalEntityType, String brazilianTaxRegime,
            Boolean taxTreatyBenefitClaimed, LocalDate taxProfileEffectiveFrom, User owner) {
        requireOwner(owner);
        InvestorData data = normalize(type, name, documentNumber, email, phone,
                nationalityCountryCode, taxResidenceCountryCode, taxResidencyStatus, foreignTaxId, foreignTaxIdCountryCode,
                taxJurisdictionStatus, nonResidentRegime, brazilianRepresentativeName,
                brazilianCustodianName, brazilianSettlementBankName, brazilianRegistrationReference,
                taxDocumentationReference, legalEntityType, brazilianTaxRegime,
                taxTreatyBenefitClaimed, taxProfileEffectiveFrom);
        ensureUnique(data, owner.getId(), null);
        try {
            return investorRepository.saveAndFlush(new Investor(
                    owner, data.type(), data.name(), data.normalizedName(), data.documentNumber(),
                    data.email(), data.phone(), data.nationalityCountryCode(), data.taxResidenceCountryCode(), data.taxResidencyStatus(),
                    data.foreignTaxId(), data.foreignTaxIdCountryCode(), data.taxJurisdictionStatus(),
                    data.nonResidentRegime(), data.brazilianRepresentativeName(), data.brazilianCustodianName(),
                    data.brazilianSettlementBankName(), data.brazilianRegistrationReference(),
                    data.taxDocumentationReference(), data.legalEntityType(), data.brazilianTaxRegime(),
                    data.taxTreatyBenefitClaimed(), data.taxProfileEffectiveFrom()));
        } catch (DataIntegrityViolationException exception) {
            if (hasConstraint(exception, "uk_investors_owner_normalized_name")
                    || hasConstraint(exception, "uk_investors_owner_document")) {
                throw new InvestorAlreadyExistsException();
            }
            throw exception;
        }
    }

    @Transactional(readOnly = true)
    public List<Investor> getAll(UUID ownerId, InvestorStatus status) {
        requireOwnerId(ownerId);
        return status == null
                ? investorRepository.findAllByOwnerIdOrderByCreatedAtDesc(ownerId)
                : investorRepository.findAllByOwnerIdAndStatusOrderByCreatedAtDesc(ownerId, status);
    }

    @Transactional(readOnly = true)
    public Investor getById(UUID id, UUID ownerId) {
        requireOwnerId(ownerId);
        return investorRepository.findByIdAndOwnerId(id, ownerId)
                .orElseThrow(() -> new InvestorNotFoundException(id));
    }

    @Transactional
    public Investor update(UUID id, InvestorType type, String name, String documentNumber,
            String email, String phone, UUID ownerId) {
        return update(id, type, name, documentNumber, email, phone, "BR", "BR", "BRAZIL_RESIDENT",
                null, null, "NON_FAVORED", "NOT_APPLICABLE",
                null, null, null, null, null,
                type == InvestorType.INSTITUTIONAL ? "COMPANY" : null,
                "NOT_APPLICABLE", false, LocalDate.now(), ownerId);
    }

    @Transactional
    public Investor update(UUID id, InvestorType type, String name, String documentNumber,
            String email, String phone, String nationalityCountryCode, String taxResidenceCountryCode, String taxResidencyStatus,
            String foreignTaxId, String foreignTaxIdCountryCode, String taxJurisdictionStatus,
            String nonResidentRegime, String brazilianRepresentativeName, String brazilianCustodianName,
            String brazilianSettlementBankName, String brazilianRegistrationReference,
            String taxDocumentationReference, String legalEntityType, String brazilianTaxRegime,
            Boolean taxTreatyBenefitClaimed, LocalDate taxProfileEffectiveFrom, UUID ownerId) {
        requireOwnerId(ownerId);
        Investor investor = investorRepository.findByIdAndOwnerIdForUpdate(id, ownerId)
                .orElseThrow(() -> new InvestorNotFoundException(id));
        if (investor.getStatus() == InvestorStatus.ARCHIVED) throw new InvestorArchivedException();
        String effectiveDocumentNumber = documentNumber == null || documentNumber.isBlank()
                ? (type == investor.getType() ? investor.getDocumentNumber() : null)
                : documentNumber;
        if (type != investor.getType() && (effectiveDocumentNumber == null || effectiveDocumentNumber.isBlank())) {
            throw new IllegalArgumentException("A new valid CPF/CNPJ is required when changing investor type");
        }
        String effectiveNationalityCountry = nationalityCountryCode == null || nationalityCountryCode.isBlank()
                ? investor.getNationalityCountryCode() : nationalityCountryCode;
        boolean sameTaxResidence = (taxResidenceCountryCode == null || taxResidenceCountryCode.equalsIgnoreCase(investor.getTaxResidenceCountryCode()))
                && (taxResidencyStatus == null || taxResidencyStatus.equalsIgnoreCase(investor.getTaxResidencyStatus()));
        String effectiveForeignTaxId = foreignTaxId == null || foreignTaxId.isBlank()
                ? (sameTaxResidence ? investor.getForeignTaxId() : null) : foreignTaxId;
        String effectiveForeignTaxIdCountry = foreignTaxIdCountryCode == null || foreignTaxIdCountryCode.isBlank()
                ? (sameTaxResidence ? investor.getForeignTaxIdCountryCode() : null) : foreignTaxIdCountryCode;
        InvestorData data = normalize(type, name, effectiveDocumentNumber, email, phone,
                effectiveNationalityCountry, taxResidenceCountryCode, taxResidencyStatus, effectiveForeignTaxId, effectiveForeignTaxIdCountry,
                taxJurisdictionStatus, nonResidentRegime, brazilianRepresentativeName,
                brazilianCustodianName, brazilianSettlementBankName, brazilianRegistrationReference,
                taxDocumentationReference, legalEntityType, brazilianTaxRegime,
                taxTreatyBenefitClaimed, taxProfileEffectiveFrom);
        ensureUnique(data, ownerId, id);
        try {
            investor.updateDetails(data.type(), data.name(), data.normalizedName(), data.documentNumber(),
                    data.email(), data.phone(), data.nationalityCountryCode(), data.taxResidenceCountryCode(), data.taxResidencyStatus(),
                    data.foreignTaxId(), data.foreignTaxIdCountryCode(), data.taxJurisdictionStatus(),
                    data.nonResidentRegime(), data.brazilianRepresentativeName(), data.brazilianCustodianName(),
                    data.brazilianSettlementBankName(), data.brazilianRegistrationReference(),
                    data.taxDocumentationReference(), data.legalEntityType(), data.brazilianTaxRegime(),
                    data.taxTreatyBenefitClaimed(), data.taxProfileEffectiveFrom());
            return investorRepository.saveAndFlush(investor);
        } catch (DataIntegrityViolationException exception) {
            if (hasConstraint(exception, "uk_investors_owner_normalized_name")
                    || hasConstraint(exception, "uk_investors_owner_document")) {
                throw new InvestorAlreadyExistsException();
            }
            throw exception;
        }
    }

    @Transactional
    public Investor archive(UUID id, UUID ownerId) {
        requireOwnerId(ownerId);
        Investor investor = investorRepository.findByIdAndOwnerIdForUpdate(id, ownerId)
                .orElseThrow(() -> new InvestorNotFoundException(id));
        investor.archive();
        return investor;
    }

    private InvestorData normalize(
            InvestorType type, String name, String documentNumber, String email, String phone,
            String nationalityCountryCode, String taxResidenceCountryCode, String taxResidencyStatus,
            String foreignTaxId, String foreignTaxIdCountryCode,
            String taxJurisdictionStatus, String nonResidentRegime,
            String brazilianRepresentativeName, String brazilianCustodianName,
            String brazilianSettlementBankName, String brazilianRegistrationReference,
            String taxDocumentationReference, String legalEntityType, String brazilianTaxRegime,
            Boolean taxTreatyBenefitClaimed, LocalDate taxProfileEffectiveFrom) {
        if (type == null) {
            throw new IllegalArgumentException("Investor type is required");
        }
        if (name == null || name.isBlank() || name.trim().length() > 150) {
            throw new IllegalArgumentException("Investor name is required and cannot exceed 150 characters");
        }
        String normalizedName = name.trim();
        String normalizedDocument = normalizeDocument(type, documentNumber);
        String normalizedEmail = email == null || email.isBlank()
                ? null : email.trim().toLowerCase(Locale.ROOT);
        String normalizedPhone = phone == null || phone.isBlank() ? null : phone.trim();
        if (normalizedPhone != null && normalizedPhone.length() > 30) {
            throw new IllegalArgumentException("Investor phone cannot exceed 30 characters");
        }
        String nationalityCountry = normalizeCountry(nationalityCountryCode, "BR");
        String residenceCountry = normalizeCountry(taxResidenceCountryCode, "BR");
        String residencyStatus = enumValue(taxResidencyStatus,
                residenceCountry.equals("BR") ? "BRAZIL_RESIDENT" : "BRAZIL_NON_RESIDENT",
                List.of("BRAZIL_RESIDENT", "BRAZIL_NON_RESIDENT"), "tax residency status");
        String foreignId = foreignTaxId == null || foreignTaxId.isBlank() ? null : foreignTaxId.trim();
        String foreignIdCountry = foreignId == null ? null : normalizeCountry(
                foreignTaxIdCountryCode, residenceCountry);
        String jurisdictionStatus = enumValue(taxJurisdictionStatus,
                residenceCountry.equals("BR") ? "NON_FAVORED" : "UNVERIFIED",
                List.of("NON_FAVORED", "FAVORED", "UNVERIFIED"), "tax jurisdiction status");
        String nonResident = enumValue(nonResidentRegime, "NOT_APPLICABLE",
                List.of("NOT_APPLICABLE", "CMN_REGISTERED", "STANDARD"), "non-resident regime");
        if (residencyStatus.equals("BRAZIL_RESIDENT") && !residenceCountry.equals("BR")) {
            throw new IllegalArgumentException("Brazilian tax residents must use BR as their tax residence country");
        }
        if (residencyStatus.equals("BRAZIL_RESIDENT") && !nonResident.equals("NOT_APPLICABLE")) {
            throw new IllegalArgumentException("Brazil non-resident investment regime is only applicable to non-residents");
        }
        if (residencyStatus.equals("BRAZIL_NON_RESIDENT") && residenceCountry.equals("BR")) {
            throw new IllegalArgumentException("A non-resident investor must provide their foreign tax residence country");
        }
        String representative = optionalText(brazilianRepresentativeName, 150, "Brazilian representative");
        String custodian = optionalText(brazilianCustodianName, 150, "Brazilian custodian");
        String settlementBank = optionalText(brazilianSettlementBankName, 150, "Brazilian settlement bank");
        String registrationReference = optionalText(brazilianRegistrationReference, 100, "Brazilian registration reference");
        String documentationReference = optionalText(taxDocumentationReference, 1000, "Tax documentation reference");
        boolean treatyClaimed = Boolean.TRUE.equals(taxTreatyBenefitClaimed);
        if (treatyClaimed && documentationReference == null) {
            throw new IllegalArgumentException("Tax treaty benefit claims require a supporting documentation reference");
        }
        if (nonResident.equals("CMN_REGISTERED")) {
            if (!residencyStatus.equals("BRAZIL_NON_RESIDENT") || normalizedDocument == null
                    || representative == null || custodian == null || settlementBank == null
                    || registrationReference == null) {
                throw new IllegalArgumentException("CMN non-resident profiles require Brazilian CPF/CNPJ, representative, custodian, settlement bank and registration reference");
            }
        }
        String entityType = legalEntityType == null || legalEntityType.isBlank()
                ? (type == InvestorType.INSTITUTIONAL ? "COMPANY" : null)
                : enumValue(legalEntityType, null,
                    List.of("COMPANY", "FUND", "TRUST", "PENSION_FUND", "SOVEREIGN_WEALTH_FUND", "OTHER"),
                    "legal entity type");
        if (type == InvestorType.INDIVIDUAL && entityType != null) {
            throw new IllegalArgumentException("Legal entity type is only applicable to institutional investors");
        }
        if (type == InvestorType.INSTITUTIONAL && entityType == null) {
            throw new IllegalArgumentException("Institutional investors require a legal entity type");
        }
        String corporateRegime = enumValue(brazilianTaxRegime, "NOT_APPLICABLE",
                List.of("NOT_APPLICABLE", "LUCRO_REAL", "LUCRO_PRESUMIDO", "SIMPLES_NACIONAL", "OTHER"),
                "Brazilian corporate tax regime");
        if (type == InvestorType.INDIVIDUAL && !corporateRegime.equals("NOT_APPLICABLE")) {
            throw new IllegalArgumentException("Brazilian corporate tax regime is only applicable to institutional investors");
        }
        return new InvestorData(type, normalizedName, normalizeName(normalizedName),
                normalizedDocument, normalizedEmail, normalizedPhone, nationalityCountry, residenceCountry,
                residencyStatus, foreignId, foreignIdCountry, jurisdictionStatus, nonResident,
                representative, custodian, settlementBank, registrationReference, documentationReference,
                entityType, corporateRegime, treatyClaimed,
                taxProfileEffectiveFrom == null ? LocalDate.now() : taxProfileEffectiveFrom);
    }

    private String normalizeName(String name) {
        return Normalizer.normalize(name, Normalizer.Form.NFD)
                .codePoints()
                .filter(codePoint -> {
                    int characterType = Character.getType(codePoint);
                    return characterType != Character.NON_SPACING_MARK
                            && characterType != Character.COMBINING_SPACING_MARK
                            && characterType != Character.ENCLOSING_MARK;
                })
                .collect(StringBuilder::new, StringBuilder::appendCodePoint, StringBuilder::append)
                .toString()
                .toLowerCase(Locale.ROOT);
    }

    private String normalizeDocument(InvestorType type, String documentNumber) {
        if (documentNumber == null || documentNumber.isBlank()) {
            return null;
        }
        String digits = documentNumber.replaceAll("\\D", "");
        boolean valid = type == InvestorType.INDIVIDUAL ? isValidCpf(digits) : isValidCnpj(digits);
        if (!valid) {
            throw new IllegalArgumentException(
                    type == InvestorType.INDIVIDUAL
                            ? "Invalid CPF. Enter an 11-digit CPF with valid check digits."
                            : "Invalid CNPJ. Enter a 14-digit CNPJ with valid check digits.");
        }
        return digits;
    }

    private boolean isValidCpf(String cpf) {
        if (cpf == null || cpf.length() != 11 || cpf.chars().distinct().count() == 1) {
            return false;
        }
        int sum = 0;
        for (int index = 0; index < 9; index++) {
            sum += Character.digit(cpf.charAt(index), 10) * (10 - index);
        }
        int firstDigit = (sum * 10) % 11;
        if (firstDigit == 10) firstDigit = 0;
        if (firstDigit != Character.digit(cpf.charAt(9), 10)) {
            return false;
        }
        sum = 0;
        for (int index = 0; index < 10; index++) {
            sum += Character.digit(cpf.charAt(index), 10) * (11 - index);
        }
        int secondDigit = (sum * 10) % 11;
        if (secondDigit == 10) secondDigit = 0;
        return secondDigit == Character.digit(cpf.charAt(10), 10);
    }

    private boolean isValidCnpj(String cnpj) {
        if (cnpj == null || cnpj.length() != 14 || cnpj.chars().distinct().count() == 1) {
            return false;
        }
        int[] firstWeights = {5, 4, 3, 2, 9, 8, 7, 6, 5, 4, 3, 2};
        int[] secondWeights = {6, 5, 4, 3, 2, 9, 8, 7, 6, 5, 4, 3, 2};
        int firstDigit = calculateCheckDigit(cnpj, firstWeights, 12);
        if (firstDigit != Character.digit(cnpj.charAt(12), 10)) {
            return false;
        }
        int secondDigit = calculateCheckDigit(cnpj, secondWeights, 13);
        return secondDigit == Character.digit(cnpj.charAt(13), 10);
    }

    private int calculateCheckDigit(String value, int[] weights, int length) {
        int sum = 0;
        for (int index = 0; index < length; index++) {
            sum += Character.digit(value.charAt(index), 10) * weights[index];
        }
        int remainder = sum % 11;
        return remainder < 2 ? 0 : 11 - remainder;
    }

    private void ensureUnique(InvestorData data, UUID ownerId, UUID currentId) {
        if (investorRepository.existsByOwnerIdAndNormalizedName(ownerId, data.normalizedName())) {
            boolean sameInvestor = currentId != null
                    && investorRepository.findByIdAndOwnerId(currentId, ownerId)
                            .map(existing -> existing.getNormalizedName().equals(data.normalizedName()))
                            .orElse(false);
            if (!sameInvestor) {
                throw new InvestorAlreadyExistsException();
            }
        }
        if (data.documentNumber() != null
                && investorRepository.existsByOwnerIdAndDocumentNumber(ownerId, data.documentNumber())) {
            boolean sameInvestor = currentId != null
                    && investorRepository.findByIdAndOwnerId(currentId, ownerId)
                            .map(existing -> data.documentNumber().equals(existing.getDocumentNumber()))
                            .orElse(false);
            if (!sameInvestor) {
                throw new InvestorAlreadyExistsException();
            }
        }
    }

    private void requireOwner(User owner) {
        if (owner == null || owner.getId() == null) {
            throw new IllegalArgumentException("Investor owner is required");
        }
    }

    private void requireOwnerId(UUID ownerId) {
        if (ownerId == null) {
            throw new IllegalArgumentException("Investor owner is required");
        }
    }

    private boolean hasConstraint(Throwable exception, String constraintName) {
        for (Throwable cause = exception; cause != null; cause = cause.getCause()) {
            if (cause.getMessage() != null && cause.getMessage().contains(constraintName)) {
                return true;
            }
        }
        return false;
    }

    private String optionalText(String value, int maxLength, String label) {
        if (value == null || value.isBlank()) return null;
        String normalized = value.trim();
        if (normalized.length() > maxLength) throw new IllegalArgumentException(label + " cannot exceed " + maxLength + " characters");
        return normalized;
    }

    private String normalizeCountry(String value, String fallback) {
        String country = value == null || value.isBlank() ? fallback : value.trim().toUpperCase(Locale.ROOT);
        if (!country.matches("[A-Z]{2}")) throw new IllegalArgumentException("Country codes must use ISO 3166-1 alpha-2");
        return country;
    }

    private String enumValue(String value, String fallback, List<String> allowed, String label) {
        String normalized = value == null || value.isBlank() ? fallback : value.trim().toUpperCase(Locale.ROOT);
        if (!allowed.contains(normalized)) throw new IllegalArgumentException("Unsupported " + label);
        return normalized;
    }

    private record InvestorData(
            InvestorType type, String name, String normalizedName, String documentNumber,
            String email, String phone, String nationalityCountryCode, String taxResidenceCountryCode, String taxResidencyStatus,
            String foreignTaxId, String foreignTaxIdCountryCode, String taxJurisdictionStatus,
            String nonResidentRegime, String brazilianRepresentativeName, String brazilianCustodianName,
            String brazilianSettlementBankName, String brazilianRegistrationReference,
            String taxDocumentationReference, String legalEntityType, String brazilianTaxRegime,
            boolean taxTreatyBenefitClaimed, LocalDate taxProfileEffectiveFrom) { }
}
