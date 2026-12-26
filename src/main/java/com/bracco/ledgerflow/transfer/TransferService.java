
package com.bracco.ledgerflow.transfer;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.bracco.ledgerflow.account.Account;
import com.bracco.ledgerflow.account.AccountNotFoundException;
import com.bracco.ledgerflow.account.AccountRepository;
import com.bracco.ledgerflow.transfer.dto.TransferResponse;
import com.bracco.ledgerflow.user.User;

@Service
public class TransferService {

    private final AccountRepository accountRepository;
    private final TransferRepository transferRepository;

    public TransferService(
            AccountRepository accountRepository,
            TransferRepository transferRepository) {
        this.accountRepository = accountRepository;
        this.transferRepository = transferRepository;
    }

    @Transactional
    public Transfer transfer(
            UUID sourceAccountId,
            UUID destinationAccountId,
            BigDecimal amount,
            User owner) {

        if (owner == null || owner.getId() == null) {
            throw new IllegalArgumentException("Transfer owner is required");
        }

        if (sourceAccountId == null || destinationAccountId == null) {
            throw new IllegalArgumentException("Account IDs are required");
        }

        if (sourceAccountId.equals(destinationAccountId)) {
            throw new IllegalArgumentException(
                    "Source and destination accounts must be different");
        }

        if (amount == null || amount.signum() <= 0) {
            throw new IllegalArgumentException(
                    "Transfer amount must be greater than zero");
        }

        try {
            amount = amount.setScale(2, RoundingMode.UNNECESSARY);
        } catch (ArithmeticException exception) {
            throw new IllegalArgumentException(
                    "Transfer amount cannot have more than two decimal places");
        }

        UUID ownerId = owner.getId();

        // Lock accounts in a deterministic order to reduce deadlocks.
        UUID firstId = sourceAccountId.toString()
                .compareTo(destinationAccountId.toString()) < 0
                ? sourceAccountId : destinationAccountId;

        UUID secondId = firstId.equals(sourceAccountId)
                ? destinationAccountId : sourceAccountId;

        Account firstAccount = accountRepository
                .findByIdAndOwnerIdForUpdate(firstId, ownerId)
                .orElseThrow(() -> new AccountNotFoundException(firstId));

        Account secondAccount = accountRepository
                .findByIdAndOwnerIdForUpdate(secondId, ownerId)
                .orElseThrow(() -> new AccountNotFoundException(secondId));

        Account sourceAccount = firstId.equals(sourceAccountId)
                ? firstAccount : secondAccount;

        Account destinationAccount = firstId.equals(destinationAccountId)
                ? firstAccount : secondAccount;

        if (sourceAccount.getBalance().compareTo(amount) < 0) {
            throw new InsufficientFundsException(sourceAccountId);
        }

        sourceAccount.debit(amount);
        destinationAccount.credit(amount);

        Transfer transfer = new Transfer(
                sourceAccount,
                destinationAccount,
                amount,
                owner
        );

        return transferRepository.save(transfer);
    }

    @Transactional(readOnly = true)
    public Page<TransferResponse> getTransfers(
            User owner,
            Pageable pageable) {

        if (owner == null || owner.getId() == null) {
            throw new IllegalArgumentException("Transfer owner is required");
        }

        return transferRepository
                .findAllByOwnerIdOrderByCreatedAtDesc(
                        owner.getId(),
                        pageable)
                .map(TransferResponse::from);
    }
}
