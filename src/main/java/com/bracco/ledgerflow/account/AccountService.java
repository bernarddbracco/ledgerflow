
package com.bracco.ledgerflow.account;

import com.bracco.ledgerflow.user.User;
import com.bracco.ledgerflow.institution.FinancialInstitution;
import com.bracco.ledgerflow.institution.FinancialInstitutionRepository;
import java.util.Currency;
import java.util.Locale;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

@Service
public class AccountService {

    private final AccountRepository accountRepository;
    private final FinancialInstitutionRepository institutionRepository;

    public AccountService(
            AccountRepository accountRepository,
            FinancialInstitutionRepository institutionRepository) {
        this.accountRepository = accountRepository;
        this.institutionRepository = institutionRepository;
    }

    @Transactional
    public Account createAccount(
            String accountNumber,
            String accountHolder,
            BigDecimal initialBalance,
            User owner) {
        if (owner == null || owner.getId() == null) {
            throw new IllegalArgumentException("Account owner is required");
        }
        FinancialInstitution fallback = institutionRepository.findByCatalogKey("OTHER")
                .orElseThrow(() -> new IllegalStateException("Fallback financial institution is missing"));
        return createAccount(accountNumber, accountHolder, initialBalance, owner,
                fallback.getId(), "BRL", AccountType.CHECKING);
    }

    @Transactional
    public Account createAccount(
            String accountNumber,
            String accountHolder,
            BigDecimal initialBalance,
            User owner,
            UUID institutionId,
            String requestedCurrency,
            AccountType accountType) {

        if (owner == null || owner.getId() == null) {
            throw new IllegalArgumentException(
                    "Account owner is required");
        }

        if (accountRepository.existsByAccountNumberAndOwnerId(
                accountNumber, owner.getId())) {
            throw new AccountAlreadyExistsException(accountNumber);
        }

        if (initialBalance == null || initialBalance.signum() < 0) {
            throw new IllegalArgumentException("Initial balance cannot be negative");
        }
        FinancialInstitution institution = institutionId == null
                ? institutionRepository.findByCatalogKey("OTHER")
                    .filter(FinancialInstitution::isActive)
                    .orElseThrow(() -> new IllegalStateException("Fallback financial institution OTHER is missing or inactive"))
                : institutionRepository.findByIdAndActiveTrue(institutionId)
                    .orElseThrow(() -> new IllegalArgumentException("Selected financial institution is not active"));
        String currency = requestedCurrency == null ? "" : requestedCurrency.trim().toUpperCase(Locale.ROOT);
        try {
            Currency.getInstance(currency);
        } catch (IllegalArgumentException exception) {
            throw new IllegalArgumentException("Unsupported ISO 4217 currency: " + currency);
        }
        if (accountType == null) throw new IllegalArgumentException("Account type is required");

        Account account = new Account(
                accountNumber, accountHolder, initialBalance, owner, institution, currency, accountType
        );

        try {
            return accountRepository.saveAndFlush(account);
        } catch (DataIntegrityViolationException exception) {
            if (hasConstraint(exception, "uk_accounts_owner_account_number")) {
                throw new AccountAlreadyExistsException(accountNumber);
            }
            throw exception;
        }
    }

    private boolean hasConstraint(Throwable exception, String constraintName) {
        for (Throwable cause = exception; cause != null; cause = cause.getCause()) {
            if (cause.getMessage() != null
                    && cause.getMessage().contains(constraintName)) {
                return true;
            }
        }
        return false;
    }

    @Transactional(readOnly = true)
    public Account getAccountById(UUID id, UUID ownerId) {
        return accountRepository.findByIdAndOwnerId(id, ownerId)
                .orElseThrow(() -> new AccountNotFoundException(id));
    }

    @Transactional(readOnly = true)
    public List<Account> getAllAccounts(UUID ownerId) {
        return accountRepository.findAllByOwnerId(ownerId);
    }
}
