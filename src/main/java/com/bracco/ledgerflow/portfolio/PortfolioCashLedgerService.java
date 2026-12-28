package com.bracco.ledgerflow.portfolio;

import com.bracco.ledgerflow.portfolio.dto.CreatePortfolioCashEntryRequest;
import com.bracco.ledgerflow.account.AccountRepository;
import com.bracco.ledgerflow.instrument.InvestmentInstrumentRepository;
import com.bracco.ledgerflow.portfolio.dto.PortfolioCashLedgerEntryResponse;
import com.bracco.ledgerflow.portfolio.dto.PortfolioCashSnapshotResponse;
import com.bracco.ledgerflow.portfolio.dto.ReversePortfolioCashEntryRequest;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Currency;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class PortfolioCashLedgerService {
    private static final int SCALE = 8;
    private static final ZoneId BUSINESS_ZONE = ZoneId.of("America/Sao_Paulo");

    private final PortfolioRepository portfolioRepository;
    private final AccountRepository accountRepository;
    private final InvestmentInstrumentRepository instrumentRepository;
    private final JdbcTemplate jdbcTemplate;

    public PortfolioCashLedgerService(
            PortfolioRepository portfolioRepository,
            AccountRepository accountRepository,
            InvestmentInstrumentRepository instrumentRepository,
            JdbcTemplate jdbcTemplate) {
        this.portfolioRepository = portfolioRepository;
        this.accountRepository = accountRepository;
        this.instrumentRepository = instrumentRepository;
        this.jdbcTemplate = jdbcTemplate;
    }

    @Transactional
    public void lockPortfolioForProjection(UUID portfolioId, UUID ownerId) {
        portfolioRepository.findByIdAndOwnerIdForUpdate(portfolioId, ownerId)
                .orElseThrow(() -> new PortfolioNotFoundException(portfolioId));
    }

    @Transactional
    public PortfolioCashLedgerEntryResponse createEntry(
            UUID portfolioId, UUID ownerId, CreatePortfolioCashEntryRequest request) {
        requireIds(portfolioId, ownerId);
        if (request == null) {
            throw new IllegalArgumentException("Cash ledger entry is required");
        }
        Portfolio portfolio = portfolioRepository.findByIdAndOwnerIdForUpdate(portfolioId, ownerId)
                .orElseThrow(() -> new PortfolioNotFoundException(portfolioId));
        if (portfolio.getStatus() != PortfolioStatus.ACTIVE) {
            throw new PortfolioArchivedException();
        }

        String currency = normalizeCurrency(request.currency());
        BigDecimal amount = normalizeAmount(request.amount());
        BigDecimal signedAmount = signedAmount(request.entryType(), amount);
        String description = normalizeOptionalText(request.description());
        String reason = request.reason().trim();
        validateLinkedReferences(portfolioId, ownerId, currency, request.instrumentId(), request.sourceAccountId(), request.destinationAccountId());
        Instant createdAt = Instant.now();
        UUID id = UUID.randomUUID();
        jdbcTemplate.update("""
                INSERT INTO public.portfolio_cash_ledger_entries (
                    id, owner_id, portfolio_id, currency, entry_type, effective_date,
                    signed_amount, description, instrument_id, source_account_id, destination_account_id,
                    actor, reason, created_at
                )
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """,
                id, ownerId, portfolioId, currency, request.entryType().name(),
                request.effectiveDate(), signedAmount, description, request.instrumentId(),
                request.sourceAccountId(), request.destinationAccountId(),
                ownerId.toString(), reason, java.sql.Timestamp.from(createdAt));

        rebuildCashSnapshots(portfolioId, currency);
        return new PortfolioCashLedgerEntryResponse(
                id, request.entryType().name(), request.effectiveDate(), currency,
                signedAmount, description, request.instrumentId(), request.sourceAccountId(),
                request.destinationAccountId(), null, null, null, ownerId.toString(), reason, createdAt);
    }

    @Transactional
    public PortfolioCashLedgerEntryResponse reverseEntry(
            UUID portfolioId, UUID entryId, UUID ownerId, ReversePortfolioCashEntryRequest request) {
        requireIds(portfolioId, ownerId);
        if (entryId == null || request == null) {
            throw new IllegalArgumentException("Cash entry and reversal request are required");
        }
        portfolioRepository.findByIdAndOwnerIdForUpdate(portfolioId, ownerId)
                .orElseThrow(() -> new PortfolioNotFoundException(portfolioId));
        List<CashLedgerEntry> originals = jdbcTemplate.query("""
                SELECT id, entry_type, effective_date, currency, signed_amount, description,
                       instrument_id, source_account_id, destination_account_id,
                       source_transaction_id, reverses_entry_id, correction_group_id,
                       actor, reason, created_at
                FROM public.portfolio_cash_ledger_entries
                WHERE id = ? AND portfolio_id = ?
                FOR UPDATE
                """, (rs, row) -> new CashLedgerEntry(
                        rs.getObject("id", UUID.class), rs.getBigDecimal("signed_amount"),
                        rs.getObject("effective_date", LocalDate.class),
                        rs.getString("entry_type"), rs.getString("currency"),
                        rs.getObject("source_transaction_id", UUID.class),
                        rs.getObject("instrument_id", UUID.class),
                        rs.getObject("source_account_id", UUID.class),
                        rs.getObject("destination_account_id", UUID.class)),
                entryId, portfolioId);
        if (originals.isEmpty()) {
            throw new PortfolioCashLedgerEntryNotFoundException(entryId);
        }
        CashLedgerEntry original = originals.get(0);
        if (original.sourceTransactionId() != null) {
            throw new IllegalStateException(
                    "Investment cash entries must be corrected through the investment transaction correction workflow");
        }
        if ("REVERSAL".equals(original.entryType())) {
            throw new IllegalStateException("A reversal entry cannot be reversed directly");
        }
        if (request.effectiveDate().isBefore(original.effectiveDate())) {
            throw new IllegalArgumentException("A cash reversal cannot predate the original entry");
        }
        Integer existingReversals = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM public.portfolio_cash_ledger_entries WHERE reverses_entry_id = ?",
                Integer.class, entryId);
        if (existingReversals != null && existingReversals > 0) {
            throw new IllegalStateException("This cash entry has already been reversed");
        }
        String currency = original.currency();
        UUID correctionGroupId = UUID.randomUUID();
        Instant createdAt = Instant.now();
        UUID reversalId = UUID.randomUUID();
        String reason = request.reason().trim();
        BigDecimal reversedAmount = original.signedAmount().negate();
        jdbcTemplate.update("""
                INSERT INTO public.portfolio_cash_ledger_entries (
                    id, owner_id, portfolio_id, currency, entry_type, effective_date,
                    signed_amount, description, instrument_id, source_account_id, destination_account_id,
                    reverses_entry_id, correction_group_id, actor, reason, created_at
                )
                VALUES (?, ?, ?, ?, 'REVERSAL', ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """,
                reversalId, ownerId, portfolioId, currency, request.effectiveDate(), reversedAmount,
                "Reversal of cash ledger entry " + entryId, original.instrumentId(),
                original.sourceAccountId(), original.destinationAccountId(), entryId, correctionGroupId,
                ownerId.toString(), reason, java.sql.Timestamp.from(createdAt));
        rebuildCashSnapshots(portfolioId, currency);
        return new PortfolioCashLedgerEntryResponse(
                reversalId, "REVERSAL", request.effectiveDate(), currency, reversedAmount,
                "Reversal of cash ledger entry " + entryId, original.instrumentId(),
                original.sourceAccountId(), original.destinationAccountId(), null, entryId, correctionGroupId,
                ownerId.toString(), reason, createdAt);
    }

    @Transactional
    public PortfolioCashLedgerEntryResponse correctEntry(
            UUID portfolioId, UUID entryId, UUID ownerId, CreatePortfolioCashEntryRequest request) {
        requireIds(portfolioId, ownerId);
        if (entryId == null || request == null) {
            throw new IllegalArgumentException("Cash entry and correction request are required");
        }
        Portfolio portfolio = portfolioRepository.findByIdAndOwnerIdForUpdate(portfolioId, ownerId)
                .orElseThrow(() -> new PortfolioNotFoundException(portfolioId));
        if (portfolio.getStatus() != PortfolioStatus.ACTIVE) {
            throw new PortfolioArchivedException();
        }

        List<CashLedgerEntry> originals = jdbcTemplate.query("""
                SELECT id, entry_type, effective_date, currency, signed_amount,
                       source_transaction_id, instrument_id, source_account_id, destination_account_id
                FROM public.portfolio_cash_ledger_entries
                WHERE id = ? AND portfolio_id = ?
                FOR UPDATE
                """, (rs, row) -> new CashLedgerEntry(
                        rs.getObject("id", UUID.class), rs.getBigDecimal("signed_amount"),
                        rs.getObject("effective_date", LocalDate.class),
                        rs.getString("entry_type"), rs.getString("currency"),
                        rs.getObject("source_transaction_id", UUID.class),
                        rs.getObject("instrument_id", UUID.class),
                        rs.getObject("source_account_id", UUID.class),
                        rs.getObject("destination_account_id", UUID.class)),
                entryId, portfolioId);
        if (originals.isEmpty()) {
            throw new PortfolioCashLedgerEntryNotFoundException(entryId);
        }
        CashLedgerEntry original = originals.get(0);
        if (original.sourceTransactionId() != null) {
            throw new IllegalStateException(
                    "Investment cash entries must be corrected through the investment transaction correction workflow");
        }
        if ("REVERSAL".equals(original.entryType())) {
            throw new IllegalStateException("A reversal entry cannot be corrected directly");
        }
        Integer existingReversals = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM public.portfolio_cash_ledger_entries WHERE reverses_entry_id = ?",
                Integer.class, entryId);
        if (existingReversals != null && existingReversals > 0) {
            throw new IllegalStateException("This cash entry has already been reversed or corrected");
        }

        String correctedCurrency = normalizeCurrency(request.currency());
        validateLinkedReferences(portfolioId, ownerId, correctedCurrency, request.instrumentId(), request.sourceAccountId(), request.destinationAccountId());
        BigDecimal correctedAmount = normalizeAmount(request.amount());
        BigDecimal correctedSignedAmount = signedAmount(request.entryType(), correctedAmount);
        String description = normalizeOptionalText(request.description());
        String reason = request.reason().trim();
        UUID correctionGroupId = UUID.randomUUID();
        Instant createdAt = Instant.now();
        UUID reversalId = UUID.randomUUID();
        UUID correctedId = UUID.randomUUID();
        BigDecimal reversedAmount = original.signedAmount().negate();

        jdbcTemplate.update("""
                INSERT INTO public.portfolio_cash_ledger_entries (
                    id, owner_id, portfolio_id, currency, entry_type, effective_date,
                    signed_amount, description, instrument_id, source_account_id, destination_account_id,
                    reverses_entry_id, correction_group_id, actor, reason, created_at
                )
                VALUES (?, ?, ?, ?, 'REVERSAL', ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """,
                reversalId, ownerId, portfolioId, original.currency(), original.effectiveDate(),
                reversedAmount, "Correction reversal of cash ledger entry " + entryId,
                original.instrumentId(), original.sourceAccountId(), original.destinationAccountId(),
                entryId, correctionGroupId, ownerId.toString(),
                "Correction: " + reason, java.sql.Timestamp.from(createdAt));

        jdbcTemplate.update("""
                INSERT INTO public.portfolio_cash_ledger_entries (
                    id, owner_id, portfolio_id, currency, entry_type, effective_date,
                    signed_amount, description, instrument_id, source_account_id, destination_account_id,
                    correction_group_id, actor, reason, created_at
                )
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """,
                correctedId, ownerId, portfolioId, correctedCurrency, request.entryType().name(),
                request.effectiveDate(), correctedSignedAmount, description, request.instrumentId(),
                request.sourceAccountId(), request.destinationAccountId(), correctionGroupId,
                ownerId.toString(), reason, java.sql.Timestamp.from(createdAt));

        rebuildCashSnapshots(portfolioId, original.currency());
        if (!original.currency().equals(correctedCurrency)) {
            rebuildCashSnapshots(portfolioId, correctedCurrency);
        }
        return new PortfolioCashLedgerEntryResponse(
                correctedId, request.entryType().name(), request.effectiveDate(), correctedCurrency,
                correctedSignedAmount, description, request.instrumentId(), request.sourceAccountId(),
                request.destinationAccountId(), null, null, correctionGroupId,
                ownerId.toString(), reason, createdAt);
    }

    @Transactional
    public List<PortfolioCashSnapshotResponse> getCashHistory(
            UUID portfolioId, UUID ownerId, String requestedCurrency) {
        Portfolio portfolio = portfolioRepository.findByIdAndOwnerIdForUpdate(portfolioId, ownerId)
                .orElseThrow(() -> new PortfolioNotFoundException(portfolioId));
        String currency = normalizeCurrency(
                requestedCurrency == null || requestedCurrency.isBlank()
                        ? portfolio.getBaseCurrency() : requestedCurrency);
        rebuildCashSnapshots(portfolioId, currency);
        return jdbcTemplate.query("""
                SELECT reference_date, currency, opening_balance, inflows, outflows,
                       closing_balance, calculation_version, calculated_at
                FROM public.portfolio_cash_snapshots
                WHERE portfolio_id = ? AND currency = ?
                ORDER BY reference_date ASC
                """, (rs, row) -> mapSnapshot(rs), portfolioId, currency);
    }

    @Transactional(readOnly = true)
    public List<PortfolioCashLedgerEntryResponse> getEntries(
            UUID portfolioId, UUID ownerId, String requestedCurrency) {
        Portfolio portfolio = requirePortfolio(portfolioId, ownerId);
        String currency = requestedCurrency == null || requestedCurrency.isBlank()
                ? null : normalizeCurrency(requestedCurrency);
        if (currency == null) {
            return jdbcTemplate.query("""
                    SELECT id, entry_type, effective_date, currency, signed_amount, description,
                           instrument_id, source_account_id, destination_account_id,
                           source_transaction_id, reverses_entry_id, correction_group_id,
                           actor, reason, created_at
                    FROM public.portfolio_cash_ledger_entries
                    WHERE portfolio_id = ?
                    ORDER BY effective_date DESC, created_at DESC, id DESC
                    LIMIT 250
                    """, (rs, row) -> mapEntry(rs), portfolioId);
        }
        return jdbcTemplate.query("""
                SELECT id, entry_type, effective_date, currency, signed_amount, description,
                       instrument_id, source_account_id, destination_account_id,
                       source_transaction_id, reverses_entry_id, correction_group_id,
                       actor, reason, created_at
                FROM public.portfolio_cash_ledger_entries
                WHERE portfolio_id = ? AND currency = ?
                ORDER BY effective_date DESC, created_at DESC, id DESC
                LIMIT 250
                """, (rs, row) -> mapEntry(rs), portfolioId, currency);
    }

    @Transactional
    public void rebuildCashSnapshots(UUID portfolioId, String currency) {
        Integer ledgerRevision = jdbcTemplate.queryForObject("""
                SELECT COUNT(*)::integer
                FROM public.portfolio_cash_ledger_entries
                WHERE portfolio_id = ? AND currency = ?
                """, Integer.class, portfolioId, currency);

        jdbcTemplate.update("""
                DELETE FROM public.portfolio_cash_snapshots
                WHERE portfolio_id = ? AND currency = ?
                """, portfolioId, currency);

        LocalDate today = LocalDate.now(BUSINESS_ZONE);
        Instant calculatedAt = Instant.now();
        jdbcTemplate.update("""
                WITH ledger_bounds AS (
                    SELECT MIN(effective_date) AS first_date
                    FROM public.portfolio_cash_ledger_entries
                    WHERE portfolio_id = ? AND currency = ?
                ),
                calendar AS (
                    SELECT generated_date::date AS reference_date
                    FROM ledger_bounds
                    CROSS JOIN LATERAL generate_series(
                        ledger_bounds.first_date::timestamp,
                        ?::timestamp,
                        INTERVAL '1 day'
                    ) AS generated_date
                    WHERE ledger_bounds.first_date IS NOT NULL
                      AND ledger_bounds.first_date <= ?
                ),
                daily_flows AS (
                    SELECT effective_date,
                           COALESCE(SUM(GREATEST(signed_amount, 0)), 0) AS inflows,
                           COALESCE(SUM(GREATEST(-signed_amount, 0)), 0) AS outflows
                    FROM public.portfolio_cash_ledger_entries
                    WHERE portfolio_id = ?
                      AND currency = ?
                      AND effective_date <= ?
                    GROUP BY effective_date
                ),
                daily_balances AS (
                    SELECT calendar.reference_date,
                           COALESCE(daily_flows.inflows, 0)::numeric(24, 8) AS inflows,
                           COALESCE(daily_flows.outflows, 0)::numeric(24, 8) AS outflows,
                           SUM(
                               COALESCE(daily_flows.inflows, 0)
                               - COALESCE(daily_flows.outflows, 0)
                           ) OVER (ORDER BY calendar.reference_date
                                   ROWS BETWEEN UNBOUNDED PRECEDING AND CURRENT ROW)
                               ::numeric(24, 8) AS closing_balance
                    FROM calendar
                    LEFT JOIN daily_flows
                      ON daily_flows.effective_date = calendar.reference_date
                )
                INSERT INTO public.portfolio_cash_snapshots (
                    id, portfolio_id, reference_date, currency, opening_balance,
                    inflows, outflows, closing_balance, calculation_version, calculated_at
                )
                SELECT gen_random_uuid(),
                       ?,
                       reference_date,
                       ?,
                       (closing_balance - inflows + outflows)::numeric(24, 8),
                       inflows,
                       outflows,
                       closing_balance,
                       GREATEST(?, 1),
                       ?
                FROM daily_balances
                ORDER BY reference_date
                """,
                portfolioId, currency, today, today,
                portfolioId, currency, today,
                portfolioId, currency,
                ledgerRevision == null ? 1 : ledgerRevision,
                java.sql.Timestamp.from(calculatedAt));
    }

    private Portfolio requirePortfolio(UUID portfolioId, UUID ownerId) {
        requireIds(portfolioId, ownerId);
        return portfolioRepository.findByIdAndOwnerId(portfolioId, ownerId)
                .orElseThrow(() -> new PortfolioNotFoundException(portfolioId));
    }

    private void requireIds(UUID portfolioId, UUID ownerId) {
        if (portfolioId == null || ownerId == null) {
            throw new IllegalArgumentException("Portfolio and owner are required");
        }
    }

    private void validateLinkedReferences(
            UUID portfolioId, UUID ownerId, String currency, UUID instrumentId,
            UUID sourceAccountId, UUID destinationAccountId) {
        if (sourceAccountId == null && destinationAccountId == null) {
            throw new IllegalArgumentException("At least one source or destination account is required for a cash movement");
        }
        if (instrumentId != null) {
            var instrument = instrumentRepository.findById(instrumentId)
                    .orElseThrow(() -> new IllegalArgumentException("Linked investment instrument was not found"));
            if (!currency.equals(instrument.getCurrency())) {
                throw new IllegalArgumentException("Cash ledger currency must match the linked instrument currency");
            }
            Integer linkedAsset = jdbcTemplate.queryForObject("""
                    SELECT (
                        EXISTS (SELECT 1 FROM public.portfolio_positions
                                WHERE portfolio_id = ? AND instrument_id = ?)
                        OR EXISTS (SELECT 1 FROM public.investment_lots
                                   WHERE portfolio_id = ? AND instrument_id = ? AND superseded_at IS NULL)
                    )::int
                    """, Integer.class, portfolioId, instrumentId, portfolioId, instrumentId);
            if (linkedAsset == null || linkedAsset != 1) {
                throw new IllegalArgumentException("Linked instrument must belong to the selected portfolio");
            }
        }
        if (sourceAccountId != null && sourceAccountId.equals(destinationAccountId)) {
            throw new IllegalArgumentException("Source and destination accounts must be different");
        }
        if (sourceAccountId != null) {
            var sourceAccount = accountRepository.findByIdAndOwnerId(sourceAccountId, ownerId)
                    .orElseThrow(() -> new IllegalArgumentException("Source account was not found for this owner"));
            if (!currency.equals(sourceAccount.getCurrency())) {
                throw new IllegalArgumentException("Source account currency must match the cash ledger currency");
            }
        }
        if (destinationAccountId != null) {
            var destinationAccount = accountRepository.findByIdAndOwnerId(destinationAccountId, ownerId)
                    .orElseThrow(() -> new IllegalArgumentException("Destination account was not found for this owner"));
            if (!currency.equals(destinationAccount.getCurrency())) {
                throw new IllegalArgumentException("Destination account currency must match the cash ledger currency");
            }
        }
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

    private BigDecimal normalizeAmount(BigDecimal amount) {
        if (amount == null || amount.signum() == 0) {
            throw new IllegalArgumentException("Cash amount must be non-zero");
        }
        try {
            BigDecimal normalized = amount.setScale(SCALE, RoundingMode.UNNECESSARY);
            if (normalized.precision() - normalized.scale() > 16) {
                throw new IllegalArgumentException("Cash amount exceeds supported precision");
            }
            return normalized;
        } catch (ArithmeticException exception) {
            throw new IllegalArgumentException("Cash amount cannot have more than 8 decimal places");
        }
    }

    private BigDecimal signedAmount(PortfolioCashEntryType type, BigDecimal amount) {
        return switch (type) {
            case CONTRIBUTION, DIVIDEND, INTEREST, AMORTIZATION -> {
                if (amount.signum() < 0) throw new IllegalArgumentException(type + " amount must be positive");
                yield amount;
            }
            case WITHDRAWAL, FEE, TAX -> {
                if (amount.signum() < 0) throw new IllegalArgumentException(type + " amount must be positive");
                yield amount.negate();
            }
            case ADJUSTMENT -> amount;
        };
    }

    private String normalizeOptionalText(String value) {
        if (value == null || value.isBlank()) return null;
        String normalized = value.trim();
        if (normalized.length() > 500) throw new IllegalArgumentException("Description cannot exceed 500 characters");
        return normalized;
    }

    private PortfolioCashLedgerEntryResponse mapEntry(ResultSet rs) throws SQLException {
        return new PortfolioCashLedgerEntryResponse(
                rs.getObject("id", UUID.class), rs.getString("entry_type"),
                rs.getDate("effective_date").toLocalDate(), rs.getString("currency"),
                rs.getBigDecimal("signed_amount"), rs.getString("description"),
                rs.getObject("instrument_id", UUID.class),
                rs.getObject("source_account_id", UUID.class),
                rs.getObject("destination_account_id", UUID.class),
                rs.getObject("source_transaction_id", UUID.class),
                rs.getObject("reverses_entry_id", UUID.class),
                rs.getObject("correction_group_id", UUID.class),
                rs.getString("actor"), rs.getString("reason"),
                rs.getTimestamp("created_at").toInstant());
    }

    private PortfolioCashSnapshotResponse mapSnapshot(ResultSet rs) throws SQLException {
        return new PortfolioCashSnapshotResponse(
                rs.getDate("reference_date").toLocalDate(), rs.getString("currency"),
                rs.getBigDecimal("opening_balance"), rs.getBigDecimal("inflows"),
                rs.getBigDecimal("outflows"), rs.getBigDecimal("closing_balance"),
                rs.getInt("calculation_version"), rs.getTimestamp("calculated_at").toInstant());
    }

    private record CashLedgerEntry(UUID id, BigDecimal signedAmount, LocalDate effectiveDate,
            String entryType, String currency, UUID sourceTransactionId,
            UUID instrumentId, UUID sourceAccountId, UUID destinationAccountId) { }

    private record DailyFlow(BigDecimal inflows, BigDecimal outflows) {
        private static final DailyFlow ZERO =
                new DailyFlow(BigDecimal.ZERO.setScale(SCALE), BigDecimal.ZERO.setScale(SCALE));
    }
}
