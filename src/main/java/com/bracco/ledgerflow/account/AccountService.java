
package com.bracco.ledgerflow.account;

import com.bracco.ledgerflow.user.User;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

@Service
public class AccountService {

    private final AccountRepository accountRepository;

    public AccountService(AccountRepository accountRepository) {
        this.accountRepository = accountRepository;
    }

    @Transactional
    public Account createAccount(
            String accountNumber,
            String accountHolder,
            BigDecimal initialBalance,
            User owner) {

        if (owner == null || owner.getId() == null) {
            throw new IllegalArgumentException(
                    "Account owner is required");
        }

        if (accountRepository.existsByAccountNumberAndOwnerId(
                accountNumber, owner.getId())) {
            throw new AccountAlreadyExistsException(accountNumber);
        }

        if (initialBalance == null || initialBalance.signum() < 0) {
            throw new IllegalArgumentException(
                    "Initial balance cannot be negative");
        }

        Account account = new Account(
                accountNumber,
                accountHolder,
                initialBalance,
                owner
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
