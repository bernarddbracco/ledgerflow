package com.bracco.ledgerflow.transfer;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.bracco.ledgerflow.account.Account;
import com.bracco.ledgerflow.account.AccountNotFoundException;
import com.bracco.ledgerflow.account.AccountRepository;
import com.bracco.ledgerflow.outbox.OutboxEventService;
import com.bracco.ledgerflow.transfer.dto.TransferResponse;
import com.bracco.ledgerflow.user.User;
import com.bracco.ledgerflow.user.UserRepository;
import com.bracco.ledgerflow.portfolio.PortfolioCashEntryType;
import com.bracco.ledgerflow.portfolio.PortfolioCashLedgerService;
import com.bracco.ledgerflow.portfolio.dto.CreatePortfolioCashEntryRequest;
import java.time.LocalDate;
import java.time.ZoneId;

@Service
public class TransferService {
    private final AccountRepository accountRepository;
    private final TransferRepository transferRepository;
    private final UserRepository userRepository;
    private final OutboxEventService outboxEventService;
    private final PortfolioCashLedgerService cashLedgerService;

    public TransferService(AccountRepository accountRepository, TransferRepository transferRepository,
                           UserRepository userRepository, OutboxEventService outboxEventService,
                           PortfolioCashLedgerService cashLedgerService) {
        this.accountRepository = accountRepository;
        this.transferRepository = transferRepository;
        this.userRepository = userRepository;
        this.outboxEventService = outboxEventService;
        this.cashLedgerService = cashLedgerService;
    }

    @Transactional
    public TransferResult transfer(UUID sourceAccountId, UUID destinationAccountId,
                                   BigDecimal amount, User owner, String idempotencyKey) {
        return transfer(sourceAccountId, destinationAccountId, null, null, amount, owner, idempotencyKey);
    }

    @Transactional
    public TransferResult transfer(UUID sourceAccountId, UUID destinationAccountId,
                                   UUID sourcePortfolioId, UUID destinationPortfolioId,
                                   BigDecimal amount, User owner, String idempotencyKey) {
        if (owner == null || owner.getId() == null) {
            throw new IllegalArgumentException("Transfer owner is required");
        }
        if (idempotencyKey == null || idempotencyKey.isBlank() || idempotencyKey.length() > 128) {
            throw new IllegalArgumentException("A valid Idempotency-Key header is required (1-128 characters)");
        }
        if ((sourcePortfolioId == null) != (destinationPortfolioId == null)) {
            throw new IllegalArgumentException("Both source and destination portfolio IDs must be provided together");
        }
        if (sourceAccountId == null || destinationAccountId == null) {
            throw new IllegalArgumentException("Account IDs are required");
        }
        if (sourceAccountId.equals(destinationAccountId)) {
            throw new IllegalArgumentException("Source and destination accounts must be different");
        }
        if (amount == null || amount.signum() <= 0) {
            throw new IllegalArgumentException("Transfer amount must be greater than zero");
        }
        try {
            amount = amount.setScale(2, RoundingMode.UNNECESSARY);
        } catch (ArithmeticException exception) {
            throw new IllegalArgumentException("Transfer amount cannot have more than two decimal places");
        }

        // A per-owner row lock serializes key reservation/checks, preventing concurrent duplicate execution.
        User lockedOwner = userRepository.findByIdForUpdate(owner.getId())
                .orElseThrow(() -> new IllegalArgumentException("Transfer owner was not found"));

        String fingerprint = fingerprint(sourceAccountId, destinationAccountId, sourcePortfolioId, destinationPortfolioId, amount);
        var previous = transferRepository.findByOwnerIdAndIdempotencyKey(lockedOwner.getId(), idempotencyKey);
        if (previous.isPresent()) {
            Transfer existing = previous.get();
            if (!fingerprint.equals(existing.getRequestFingerprint())) {
                throw new IdempotencyConflictException();
            }
            return new TransferResult(existing, true);
        }

        UUID firstId = sourceAccountId.toString().compareTo(destinationAccountId.toString()) < 0
                ? sourceAccountId : destinationAccountId;
        UUID secondId = firstId.equals(sourceAccountId) ? destinationAccountId : sourceAccountId;
        Account firstAccount = accountRepository.findByIdAndOwnerIdForUpdate(firstId, lockedOwner.getId())
                .orElseThrow(() -> new AccountNotFoundException(firstId));
        Account secondAccount = accountRepository.findByIdAndOwnerIdForUpdate(secondId, lockedOwner.getId())
                .orElseThrow(() -> new AccountNotFoundException(secondId));
        Account sourceAccount = firstId.equals(sourceAccountId) ? firstAccount : secondAccount;
        Account destinationAccount = firstId.equals(destinationAccountId) ? firstAccount : secondAccount;

        if (!sourceAccount.getCurrency().equals(destinationAccount.getCurrency())) {
            throw new IllegalArgumentException("Transfers between different currencies are not supported");
        }
        if (sourceAccount.getBalance().compareTo(amount) < 0) {
            throw new InsufficientFundsException(sourceAccountId);
        }
        sourceAccount.debit(amount);
        destinationAccount.credit(amount);
        Transfer transfer = transferRepository.save(new Transfer(sourceAccount, destinationAccount, amount,
                lockedOwner, idempotencyKey, fingerprint));

        // Reflect the bank movement in the selected portfolio cash ledgers within this transaction.
        if (sourcePortfolioId != null) {
            UUID firstPortfolioId = sourcePortfolioId.toString().compareTo(destinationPortfolioId.toString()) < 0
                    ? sourcePortfolioId : destinationPortfolioId;
            UUID secondPortfolioId = firstPortfolioId.equals(sourcePortfolioId) ? destinationPortfolioId : sourcePortfolioId;
            cashLedgerService.lockPortfolioForProjection(firstPortfolioId, lockedOwner.getId());
            if (!firstPortfolioId.equals(secondPortfolioId)) {
                cashLedgerService.lockPortfolioForProjection(secondPortfolioId, lockedOwner.getId());
            }
            LocalDate effectiveDate = LocalDate.now(ZoneId.of("America/Sao_Paulo"));
            String transferDescription = "Bank transfer " + transfer.getId();
            String transferReason = "Cash ledger impact generated from bank transfer " + transfer.getId();
            cashLedgerService.createEntry(sourcePortfolioId, lockedOwner.getId(),
                    new CreatePortfolioCashEntryRequest(PortfolioCashEntryType.ADJUSTMENT, effectiveDate,
                            sourceAccount.getCurrency(), amount.negate(), transferDescription, transferReason,
                            null, sourceAccountId, null));
            cashLedgerService.createEntry(destinationPortfolioId, lockedOwner.getId(),
                    new CreatePortfolioCashEntryRequest(PortfolioCashEntryType.ADJUSTMENT, effectiveDate,
                            destinationAccount.getCurrency(), amount, transferDescription, transferReason,
                            null, null, destinationAccountId));
        }

        // The event is persisted in the same PostgreSQL transaction as the balance changes and transfer.
        outboxEventService.recordTransferCompleted(transfer);
        return new TransferResult(transfer, false);
    }

    private String fingerprint(UUID sourceId, UUID destinationId, UUID sourcePortfolioId,
                                UUID destinationPortfolioId, BigDecimal amount) {
        String canonical = sourceId + "|" + destinationId + "|" + sourcePortfolioId + "|"
                + destinationPortfolioId + "|" + amount.toPlainString();
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(canonical.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is not available", exception);
        }
    }

    @Transactional(readOnly = true)
    public Page<TransferResponse> getTransfers(User owner, Pageable pageable) {
        if (owner == null || owner.getId() == null) {
            throw new IllegalArgumentException("Transfer owner is required");
        }
        return transferRepository.findAllByOwnerIdOrderByCreatedAtDesc(owner.getId(), pageable)
                .map(TransferResponse::from);
    }
}
