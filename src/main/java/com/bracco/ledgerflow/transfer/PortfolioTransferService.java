package com.bracco.ledgerflow.transfer;

import com.bracco.ledgerflow.portfolio.PortfolioCashEntryType;
import com.bracco.ledgerflow.portfolio.PortfolioCashLedgerService;
import com.bracco.ledgerflow.portfolio.dto.CreatePortfolioCashEntryRequest;
import com.bracco.ledgerflow.portfolio.dto.PortfolioCashLedgerEntryResponse;
import com.bracco.ledgerflow.transfer.dto.CreatePortfolioTransferRequest;
import com.bracco.ledgerflow.transfer.dto.PortfolioTransferResponse;
import com.bracco.ledgerflow.user.User;
import com.bracco.ledgerflow.user.UserRepository;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.Currency;
import java.util.HexFormat;
import java.util.Locale;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class PortfolioTransferService {
    private final JdbcTemplate jdbc;
    private final UserRepository userRepository;
    private final PortfolioCashLedgerService cashLedgerService;

    public PortfolioTransferService(JdbcTemplate jdbc, UserRepository userRepository,
                                    PortfolioCashLedgerService cashLedgerService) {
        this.jdbc = jdbc;
        this.userRepository = userRepository;
        this.cashLedgerService = cashLedgerService;
    }

    @Transactional
    public PortfolioTransferResponse transfer(User owner, CreatePortfolioTransferRequest request, String idempotencyKey) {
        if (owner == null || owner.getId() == null || request == null) {
            throw new IllegalArgumentException("Owner and portfolio transfer are required");
        }
        if (idempotencyKey == null || idempotencyKey.isBlank() || idempotencyKey.length() > 128) {
            throw new IllegalArgumentException("A valid Idempotency-Key header is required (1-128 characters)");
        }
        if (request.sourcePortfolioId().equals(request.destinationPortfolioId())) {
            throw new IllegalArgumentException("Source and destination portfolios must be different");
        }
        String currency = normalizeCurrency(request.currency());
        BigDecimal amount;
        try {
            amount = request.amount().setScale(2, RoundingMode.UNNECESSARY);
        } catch (ArithmeticException exception) {
            throw new IllegalArgumentException("Transfer amount cannot have more than two decimal places");
        }
        if (amount.signum() <= 0) throw new IllegalArgumentException("Transfer amount must be greater than zero");

        User lockedOwner = userRepository.findByIdForUpdate(owner.getId())
                .orElseThrow(() -> new IllegalArgumentException("Transfer owner was not found"));
        String fingerprint = fingerprint(request, currency, amount);
        var existing = jdbc.query("""
                SELECT id, source_portfolio_id, destination_portfolio_id, source_cash_entry_id,
                       destination_cash_entry_id, effective_date, currency, amount, created_at,
                       request_fingerprint
                FROM public.portfolio_transfer_operations
                WHERE owner_id = ? AND idempotency_key = ?
                """, (rs, row) -> new PortfolioTransferResponse(
                        rs.getObject("id", UUID.class),
                        rs.getObject("source_portfolio_id", UUID.class),
                        rs.getObject("destination_portfolio_id", UUID.class),
                        rs.getObject("source_cash_entry_id", UUID.class),
                        rs.getObject("destination_cash_entry_id", UUID.class),
                        rs.getDate("effective_date").toLocalDate(), rs.getString("currency"),
                        rs.getBigDecimal("amount"), true, rs.getTimestamp("created_at").toInstant()),
                lockedOwner.getId(), idempotencyKey);
        if (!existing.isEmpty()) {
            String storedFingerprint = jdbc.queryForObject(
                    "SELECT request_fingerprint FROM public.portfolio_transfer_operations WHERE owner_id = ? AND idempotency_key = ?",
                    String.class, lockedOwner.getId(), idempotencyKey);
            if (!fingerprint.equals(storedFingerprint)) throw new IdempotencyConflictException();
            return existing.getFirst();
        }

        UUID firstId = request.sourcePortfolioId().toString().compareTo(request.destinationPortfolioId().toString()) < 0
                ? request.sourcePortfolioId() : request.destinationPortfolioId();
        UUID secondId = firstId.equals(request.sourcePortfolioId()) ? request.destinationPortfolioId() : request.sourcePortfolioId();
        cashLedgerService.lockPortfolioForProjection(firstId, lockedOwner.getId());
        cashLedgerService.lockPortfolioForProjection(secondId, lockedOwner.getId());
        BigDecimal availableCash = jdbc.queryForObject("""
                SELECT COALESCE(SUM(signed_amount), 0)
                FROM public.portfolio_cash_ledger_entries
                WHERE portfolio_id = ? AND currency = ?
                """, BigDecimal.class, request.sourcePortfolioId(), currency);
        if (availableCash == null || availableCash.compareTo(amount) < 0) {
            throw new IllegalArgumentException("Source portfolio has insufficient cash for this transfer");
        }

        UUID transferId = UUID.randomUUID();
        String description = request.description() == null || request.description().isBlank()
                ? "Internal portfolio transfer " + transferId : request.description().trim();
        String reason = request.reason().trim();
        PortfolioCashLedgerEntryResponse debit = cashLedgerService.createEntry(
                request.sourcePortfolioId(), lockedOwner.getId(),
                new CreatePortfolioCashEntryRequest(PortfolioCashEntryType.ADJUSTMENT, request.effectiveDate(),
                        currency, amount.negate(), description, reason));
        PortfolioCashLedgerEntryResponse credit = cashLedgerService.createEntry(
                request.destinationPortfolioId(), lockedOwner.getId(),
                new CreatePortfolioCashEntryRequest(PortfolioCashEntryType.ADJUSTMENT, request.effectiveDate(),
                        currency, amount, description, reason));
        Instant createdAt = Instant.now();
        jdbc.update("""
                INSERT INTO public.portfolio_transfer_operations (
                    id, owner_id, source_portfolio_id, destination_portfolio_id,
                    source_cash_entry_id, destination_cash_entry_id, effective_date,
                    currency, amount, idempotency_key, request_fingerprint, created_at
                )
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """,
                transferId, lockedOwner.getId(), request.sourcePortfolioId(), request.destinationPortfolioId(),
                debit.id(), credit.id(), request.effectiveDate(), currency, amount,
                idempotencyKey, fingerprint, java.sql.Timestamp.from(createdAt));
        return new PortfolioTransferResponse(transferId, request.sourcePortfolioId(),
                request.destinationPortfolioId(), debit.id(), credit.id(), request.effectiveDate(),
                currency, amount, false, createdAt);
    }

    private String normalizeCurrency(String value) {
        String currency = value == null ? "" : value.trim().toUpperCase(Locale.ROOT);
        try {
            Currency.getInstance(currency);
            return currency;
        } catch (IllegalArgumentException exception) {
            throw new IllegalArgumentException("Unsupported ISO 4217 currency: " + currency);
        }
    }

    private String fingerprint(CreatePortfolioTransferRequest request, String currency, BigDecimal amount) {
        String canonical = request.sourcePortfolioId() + "|" + request.destinationPortfolioId() + "|"
                + request.effectiveDate() + "|" + currency + "|" + amount.toPlainString() + "|"
                + (request.description() == null ? "" : request.description().trim()) + "|"
                + request.reason().trim();
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(canonical.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is not available", exception);
        }
    }
}
