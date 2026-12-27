package com.bracco.ledgerflow.investor;

import com.bracco.ledgerflow.user.User;
import java.text.Normalizer;
import java.util.List;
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
    public Investor create(
            InvestorType type,
            String name,
            String documentNumber,
            String email,
            String phone,
            User owner) {
        requireOwner(owner);
        InvestorData data = normalize(type, name, documentNumber, email, phone);
        ensureUnique(data, owner.getId(), null);
        try {
            return investorRepository.saveAndFlush(new Investor(
                    owner, data.type(), data.name(), data.normalizedName(),
                    data.documentNumber(), data.email(), data.phone()));
        } catch (DataIntegrityViolationException exception) {
            if (hasConstraint(exception, "uk_investors_owner_normalized_name")) {
                throw new InvestorAlreadyExistsException();
            }
            if (hasConstraint(exception, "uk_investors_owner_document")) {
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
    public Investor update(
            UUID id,
            InvestorType type,
            String name,
            String documentNumber,
            String email,
            String phone,
            UUID ownerId) {
        requireOwnerId(ownerId);
        Investor investor = investorRepository.findByIdAndOwnerIdForUpdate(id, ownerId)
                .orElseThrow(() -> new InvestorNotFoundException(id));
        if (investor.getStatus() == InvestorStatus.ARCHIVED) {
            throw new InvestorArchivedException();
        }

        InvestorData data = normalize(type, name, documentNumber, email, phone);
        ensureUnique(data, ownerId, id);
        try {
            investor.updateDetails(
                    data.type(), data.name(), data.normalizedName(),
                    data.documentNumber(), data.email(), data.phone());
            return investorRepository.saveAndFlush(investor);
        } catch (DataIntegrityViolationException exception) {
            if (hasConstraint(exception, "uk_investors_owner_normalized_name")) {
                throw new InvestorAlreadyExistsException();
            }
            if (hasConstraint(exception, "uk_investors_owner_document")) {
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
            InvestorType type,
            String name,
            String documentNumber,
            String email,
            String phone) {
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
        return new InvestorData(
                type,
                normalizedName,
                normalizeName(normalizedName),
                normalizedDocument,
                normalizedEmail,
                normalizedPhone
        );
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

    private record InvestorData(
            InvestorType type,
            String name,
            String normalizedName,
            String documentNumber,
            String email,
            String phone) {
    }
}
