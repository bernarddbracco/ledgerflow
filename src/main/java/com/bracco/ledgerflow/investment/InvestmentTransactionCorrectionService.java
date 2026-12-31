package com.bracco.ledgerflow.investment;

import com.bracco.ledgerflow.investment.dto.CancelInvestmentTransactionRequest;
import com.bracco.ledgerflow.investment.dto.CancelInvestmentTransactionResponse;
import com.bracco.ledgerflow.investment.dto.CorrectInvestmentTransactionRequest;
import com.bracco.ledgerflow.investment.dto.InvestmentTransactionAuditEntryResponse;
import com.bracco.ledgerflow.investment.dto.CorrectInvestmentTransactionResponse;
import com.bracco.ledgerflow.investment.dto.InvestmentTransactionResponse;
import com.bracco.ledgerflow.portfolio.InvestmentTransactionReprocessingResult;
import com.bracco.ledgerflow.outbox.OutboxEventService;
import com.bracco.ledgerflow.portfolio.InvestmentPositionProjectionService;
import com.bracco.ledgerflow.portfolio.PortfolioCashLedgerService;
import com.bracco.ledgerflow.portfolio.Portfolio;
import com.bracco.ledgerflow.portfolio.PortfolioArchivedException;
import com.bracco.ledgerflow.portfolio.PortfolioNotFoundException;
import com.bracco.ledgerflow.portfolio.PortfolioRepository;
import com.bracco.ledgerflow.user.User;
import com.bracco.ledgerflow.user.UserRepository;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class InvestmentTransactionCorrectionService {
    private static final int SCALE = 8;

    private final UserRepository userRepository;
    private final PortfolioRepository portfolioRepository;
    private final InvestmentTransactionRepository transactionRepository;
    private final InvestmentLotRepository lotRepository;
    private final InvestmentPositionProjectionService projectionService;
    private final JdbcTemplate jdbcTemplate;
    private final OutboxEventService outboxEventService;
    private final PortfolioCashLedgerService cashLedgerService;

    public InvestmentTransactionCorrectionService(
            UserRepository userRepository,
            PortfolioRepository portfolioRepository,
            InvestmentTransactionRepository transactionRepository,
            InvestmentLotRepository lotRepository,
            InvestmentPositionProjectionService projectionService,
            JdbcTemplate jdbcTemplate,
            OutboxEventService outboxEventService,
            PortfolioCashLedgerService cashLedgerService) {
        this.userRepository = userRepository;
        this.portfolioRepository = portfolioRepository;
        this.transactionRepository = transactionRepository;
        this.lotRepository = lotRepository;
        this.projectionService = projectionService;
        this.jdbcTemplate = jdbcTemplate;
        this.outboxEventService = outboxEventService;
        this.cashLedgerService = cashLedgerService;
    }

    @Transactional
    public CorrectInvestmentTransactionResponse correct(
            UUID transactionId, UUID ownerId, CorrectInvestmentTransactionRequest request) {
        return correct(transactionId, ownerId, request, false, null);
    }

    @Transactional
    public CorrectInvestmentTransactionResponse correct(
            UUID transactionId, UUID ownerId, CorrectInvestmentTransactionRequest request,
            boolean cancelLaterTransactions, String cascadeCancellationReason) {
        if (transactionId == null || ownerId == null || request == null) {
            throw new IllegalArgumentException("Transaction, owner and correction request are required");
        }
        User owner = userRepository.findByIdForUpdate(ownerId)
                .orElseThrow(() -> new IllegalArgumentException("Transaction owner was not found"));
        InvestmentTransaction transaction = transactionRepository.findByIdAndOwnerIdForUpdate(
                        transactionId, ownerId)
                .orElseThrow(() -> new InvestmentTransactionNotFoundException(transactionId));
        Portfolio portfolio = portfolioRepository.findByIdAndOwnerIdForUpdate(
                        transaction.getPortfolio().getId(), ownerId)
                .orElseThrow(() -> new PortfolioNotFoundException(transaction.getPortfolio().getId()));
        if (portfolio.getStatus() != com.bracco.ledgerflow.portfolio.PortfolioStatus.ACTIVE) {
            throw new PortfolioArchivedException();
        }
        if (transaction.getStatus() != InvestmentTransactionStatus.CONFIRMED) {
            throw new IllegalStateException("Only confirmed investment transactions can be corrected");
        }
        if (request.expectedRevision() != transaction.getRevision()) {
            throw new InvestmentTransactionRevisionConflictException(
                    request.expectedRevision(), transaction.getRevision());
        }
        if (request.settlementDate().isBefore(request.tradeDate())) {
            throw new IllegalArgumentException("Settlement date cannot precede trade date");
        }

        BigDecimal quantity = normalize(request.quantity(), "Quantity", true);
        BigDecimal unitPrice = normalize(request.unitPrice(), "Unit price", true);
        BigDecimal fees = normalize(request.fees(), "Fees", false);
        if (request.side() == InvestmentTransactionSide.BUY && request.allocationMethod() != null) {
            throw new IllegalArgumentException("Lot allocation method only applies to sell transactions");
        }
        if (request.side() == InvestmentTransactionSide.SELL
                && request.allocationMethod() != null
                && request.allocationMethod() != LotAllocationMethod.FIFO) {
            throw new IllegalArgumentException("Unsupported lot allocation method");
        }
        if (request.confirmedShortQuantity() != null && request.side() != InvestmentTransactionSide.SELL) {
            throw new IllegalArgumentException("Short-selling confirmation only applies to sales");
        }

        BigDecimal grossAmount = quantity.multiply(unitPrice).setScale(SCALE, RoundingMode.HALF_UP);
        if (grossAmount.signum() <= 0 || grossAmount.precision() - grossAmount.scale() > 16) {
            throw new IllegalArgumentException("Corrected gross amount exceeds supported precision");
        }
        if (request.side() == InvestmentTransactionSide.SELL && fees.compareTo(grossAmount) >= 0) {
            throw new IllegalArgumentException("Fees must be lower than gross sale amount");
        }
        BigDecimal netAmount = request.side() == InvestmentTransactionSide.BUY
                ? grossAmount.add(fees).setScale(SCALE, RoundingMode.HALF_UP)
                : grossAmount.subtract(fees).setScale(SCALE, RoundingMode.HALF_UP);
        if (netAmount.signum() <= 0 || netAmount.precision() - netAmount.scale() > 16) {
            throw new IllegalArgumentException("Corrected net amount exceeds supported precision");
        }

        if (request.side() == InvestmentTransactionSide.SELL) {
            BigDecimal available = availableBefore(transaction, request.tradeDate());
            BigDecimal shortQuantity = quantity.subtract(available).max(BigDecimal.ZERO);
            if (shortQuantity.signum() > 0 && (request.confirmedShortQuantity() == null
                    || request.confirmedShortQuantity().compareTo(shortQuantity) != 0)) {
                throw new ShortSellingConfirmationRequiredException(available, quantity, shortQuantity);
            }
            if (shortQuantity.signum() == 0 && request.confirmedShortQuantity() != null) {
                throw new IllegalArgumentException(
                        "The position changed and no short-selling confirmation is required; retry without it");
            }
        }

        InvestmentTransactionSide previousSide = transaction.getSide();
        BigDecimal previousNetAmount = transaction.getNetAmount();
        java.time.LocalDate previousSettlementDate = transaction.getSettlementDate();
        String beforeValues = valuesJson(transaction.getSide(), transaction.getQuantity(),
                transaction.getUnitPrice(), transaction.getFees(), transaction.getGrossAmount(),
                transaction.getNetAmount(), transaction.getTradeDate(), transaction.getSettlementDate(),
                transaction.getAllocationMethod());
        boolean sameFinancialValues = sameValues(transaction, request, quantity, unitPrice, fees, grossAmount, netAmount);
        boolean taxOnlyCorrection = sameFinancialValues
                && (request.manualIncomeTaxAmount() != null || request.manualIofAmount() != null || request.clearManualTaxOverride());
        if (sameFinancialValues && !taxOnlyCorrection) {
            throw new IllegalArgumentException("Correction must change transaction values or provide corrected tax amounts");
        }
        if (!taxOnlyCorrection) {
            cancelLaterTransactions(ownerId, transaction.getPortfolio().getId(), transaction.getInstrument().getId(),
                    request.tradeDate(), transactionId, cancelLaterTransactions, cascadeCancellationReason,
                    "correction");
        } else {
            List<Integer> revisions = jdbcTemplate.queryForList("""
                    SELECT calculation_version FROM portfolio_positions
                     WHERE portfolio_id = ? AND instrument_id = ?
                    """, Integer.class, transaction.getPortfolio().getId(), transaction.getInstrument().getId());
            int calculationRevision = revisions.isEmpty() ? 0 : revisions.getFirst();
            return new CorrectInvestmentTransactionResponse(
                    InvestmentTransactionResponse.from(transaction),
                    calculationRevision,
                    "TAX_ONLY",
                    transaction.getTradeDate(),
                    List.of("Tax assessment updated; portfolio positions and cash projections were not changed."));
        }
        int nextRevision = transaction.getRevision() + 1;
        transaction.correct(request.side(), quantity, unitPrice, fees, grossAmount, netAmount,
                request.tradeDate(), request.settlementDate(), request.allocationMethod());
        transactionRepository.saveAndFlush(transaction);

        String afterValues = valuesJson(transaction.getSide(), transaction.getQuantity(),
                transaction.getUnitPrice(), transaction.getFees(), transaction.getGrossAmount(),
                transaction.getNetAmount(), transaction.getTradeDate(), transaction.getSettlementDate(),
                transaction.getAllocationMethod());
        Instant occurredAt = Instant.now();
        String actor = ownerId.toString();
        jdbcTemplate.update("""
                INSERT INTO public.investment_transaction_audit_logs (
                    id, investment_transaction_id, revision, action, actor, reason,
                    occurred_at, before_values, after_values
                ) VALUES (?, ?, ?, 'CORRECTED', ?, ?, ?, ?::jsonb, ?::jsonb)
                """,
                UUID.randomUUID(), transactionId, nextRevision, actor, request.reason().trim(),
                java.sql.Timestamp.from(occurredAt), beforeValues, afterValues);

        InvestmentTransactionReprocessingResult reprocessing = projectionService.rebuildAfterTransactionCorrection(
                ownerId, transaction.getPortfolio().getId(), transaction.getInstrument().getId(),
                transactionId, request.tradeDate(), nextRevision);
        appendCashCorrection(transaction, occurredAt, previousSide, previousNetAmount, previousSettlementDate, request.reason().trim(), true);
        cashLedgerService.rebuildCashSnapshots(transaction.getPortfolio().getId(), transaction.getCurrency());
        outboxEventService.recordInvestmentTransactionCorrected(
                transaction, nextRevision, actor, request.reason().trim(), beforeValues, afterValues);
        return new CorrectInvestmentTransactionResponse(
                InvestmentTransactionResponse.from(transaction),
                reprocessing.calculationRevision(),
                reprocessing.status(),
                reprocessing.reprocessedFrom(),
                reprocessing.report());
    }

    @Transactional
    public CancelInvestmentTransactionResponse cancel(
            UUID transactionId, UUID ownerId, CancelInvestmentTransactionRequest request) {
        return cancel(transactionId, ownerId, request, false, null);
    }

    @Transactional
    public CancelInvestmentTransactionResponse cancel(
            UUID transactionId, UUID ownerId, CancelInvestmentTransactionRequest request,
            boolean cancelLaterTransactions, String cascadeCancellationReason) {
        if (transactionId == null || ownerId == null || request == null) {
            throw new IllegalArgumentException("Transaction, owner and cancellation request are required");
        }
        userRepository.findByIdForUpdate(ownerId)
                .orElseThrow(() -> new IllegalArgumentException("Transaction owner was not found"));
        InvestmentTransaction transaction = transactionRepository.findByIdAndOwnerIdForUpdate(
                        transactionId, ownerId)
                .orElseThrow(() -> new InvestmentTransactionNotFoundException(transactionId));
        Portfolio portfolio = portfolioRepository.findByIdAndOwnerIdForUpdate(
                        transaction.getPortfolio().getId(), ownerId)
                .orElseThrow(() -> new PortfolioNotFoundException(transaction.getPortfolio().getId()));
        if (portfolio.getStatus() != com.bracco.ledgerflow.portfolio.PortfolioStatus.ACTIVE) {
            throw new PortfolioArchivedException();
        }
        if (transaction.getStatus() != InvestmentTransactionStatus.CONFIRMED) {
            throw new IllegalStateException("Only confirmed investment transactions can be cancelled");
        }
        if (request.expectedRevision() != transaction.getRevision()) {
            throw new InvestmentTransactionRevisionConflictException(
                    request.expectedRevision(), transaction.getRevision());
        }
        cancelLaterTransactions(ownerId, transaction.getPortfolio().getId(), transaction.getInstrument().getId(),
                transaction.getTradeDate(), transactionId, cancelLaterTransactions, cascadeCancellationReason,
                "cancellation");

        String beforeValues = withStatus(valuesJson(transaction.getSide(), transaction.getQuantity(),
                transaction.getUnitPrice(), transaction.getFees(), transaction.getGrossAmount(),
                transaction.getNetAmount(), transaction.getTradeDate(), transaction.getSettlementDate(),
                transaction.getAllocationMethod()), InvestmentTransactionStatus.CONFIRMED);
        int nextRevision = transaction.getRevision() + 1;
        InvestmentTransactionSide previousSide = transaction.getSide();
        BigDecimal previousNetAmount = transaction.getNetAmount();
        java.time.LocalDate previousSettlementDate = transaction.getSettlementDate();
        transaction.cancel();
        transactionRepository.saveAndFlush(transaction);

        String afterValues = withStatus(valuesJson(transaction.getSide(), transaction.getQuantity(),
                transaction.getUnitPrice(), transaction.getFees(), transaction.getGrossAmount(),
                transaction.getNetAmount(), transaction.getTradeDate(), transaction.getSettlementDate(),
                transaction.getAllocationMethod()), InvestmentTransactionStatus.CANCELLED);
        Instant occurredAt = Instant.now();
        String actor = ownerId.toString();
        String reason = request.reason().trim();
        jdbcTemplate.update("""
                INSERT INTO public.investment_transaction_audit_logs (
                    id, investment_transaction_id, revision, action, actor, reason,
                    occurred_at, before_values, after_values
                ) VALUES (?, ?, ?, 'VOIDED', ?, ?, ?, ?::jsonb, ?::jsonb)
                """,
                UUID.randomUUID(), transactionId, nextRevision, actor, reason,
                java.sql.Timestamp.from(occurredAt), beforeValues, afterValues);

        InvestmentTransactionReprocessingResult reprocessing = projectionService.rebuildAfterTransactionCorrection(
                ownerId, transaction.getPortfolio().getId(), transaction.getInstrument().getId(),
                transactionId, transaction.getTradeDate(), nextRevision);
        appendCashCorrection(transaction, occurredAt, previousSide, previousNetAmount,
                previousSettlementDate, reason, false);
        cashLedgerService.rebuildCashSnapshots(transaction.getPortfolio().getId(), transaction.getCurrency());
        outboxEventService.recordInvestmentTransactionCancelled(
                transaction, nextRevision, actor, reason, beforeValues, afterValues);
        return new CancelInvestmentTransactionResponse(
                InvestmentTransactionResponse.from(transaction),
                reprocessing.calculationRevision(),
                reprocessing.status(),
                reprocessing.reprocessedFrom(),
                reprocessing.report());
    }

    @Transactional
    public void cancelLaterTransactionsForNewOperation(
            UUID ownerId, UUID portfolioId, UUID instrumentId, java.time.LocalDate tradeDate,
            boolean confirmed, String reason) {
        cancelLaterTransactions(ownerId, portfolioId, instrumentId, tradeDate, null,
                confirmed, reason, "new retroactive operation");
    }

    private void cancelLaterTransactions(
            UUID ownerId, UUID portfolioId, UUID instrumentId, java.time.LocalDate tradeDate,
            UUID excludedTransactionId, boolean confirmed, String reason, String operation) {
        List<InvestmentTransaction> laterCandidates = transactionRepository
                .findAllByPortfolioIdAndInstrumentIdAndStatusAndTradeDateGreaterThanOrderByTradeDateAscCreatedAtAscIdAsc(
                        portfolioId, instrumentId, InvestmentTransactionStatus.CONFIRMED, tradeDate);
        if (laterCandidates.isEmpty()) {
            return;
        }
        Instant baselineAt = jdbcTemplate.queryForObject("""
                SELECT dateexecuted
                FROM public.databasechangelog
                WHERE id = '20261227-006-investment-lot-accounting'
                ORDER BY orderexecuted
                LIMIT 1
                """, (resultSet, rowNumber) -> resultSet.getTimestamp(1).toInstant());
        if (baselineAt == null) {
            throw new IllegalStateException("Investment lot accounting baseline could not be found");
        }
        List<InvestmentTransaction> later = laterCandidates.stream()
                .filter(item -> item.getCreatedAt().isAfter(baselineAt))
                .filter(item -> !item.getId().equals(excludedTransactionId))
                .toList();
        if (later.isEmpty()) {
            return;
        }
        if (!confirmed) {
            throw new DependentInvestmentTransactionsException(later.stream()
                    .map(com.bracco.ledgerflow.investment.dto.DependentInvestmentTransactionResponse::from)
                    .toList());
        }
        if (reason == null || reason.isBlank()) {
            throw new IllegalArgumentException("A reason is required to cancel later investment operations");
        }
        String cancellationReason = ("Automatically cancelled to preserve the investment history after "
                + operation + ". " + reason.trim());
        if (cancellationReason.length() > 500) {
            cancellationReason = cancellationReason.substring(0, 500);
        }
        java.util.ArrayList<InvestmentTransaction> reverseChronological = new java.util.ArrayList<>(later);
        java.util.Collections.reverse(reverseChronological);
        for (InvestmentTransaction dependent : reverseChronological) {
            cancel(dependent.getId(), ownerId,
                    new CancelInvestmentTransactionRequest(dependent.getRevision(), cancellationReason));
        }
    }

    private String withStatus(String values, InvestmentTransactionStatus status) {
        return values.substring(0, values.length() - 1) + ",\"status\":\"" + status.name() + "\"}";
    }

    @Transactional(readOnly = true)
    public List<InvestmentTransactionAuditEntryResponse> getAuditHistory(UUID transactionId, UUID ownerId) {
        if (transactionRepository.findByIdAndOwnerId(transactionId, ownerId).isEmpty()) {
            throw new InvestmentTransactionNotFoundException(transactionId);
        }
        return jdbcTemplate.query("""
                SELECT id, investment_transaction_id, revision, action, actor, reason,
                       occurred_at, before_values::text AS before_values, after_values::text AS after_values
                FROM public.investment_transaction_audit_logs
                WHERE investment_transaction_id = ?
                ORDER BY revision DESC, occurred_at DESC
                """,
                (rs, row) -> mapAudit(rs), transactionId);
    }

    private BigDecimal availableBefore(InvestmentTransaction transaction, java.time.LocalDate tradeDate) {
        Instant baselineAt = lotRepository.findLegacyOpeningBaselineAt(
                transaction.getPortfolio().getId(), transaction.getInstrument().getId());
        BigDecimal legacyQuantity = lotRepository.sumLegacyOpeningQuantity(
                transaction.getPortfolio().getId(), transaction.getInstrument().getId());
        String baselinePredicate = baselineAt == null ? "" : " AND created_at > ?";
        String sql = """
                SELECT COALESCE(SUM(CASE WHEN side = 'BUY' THEN quantity ELSE -quantity END), 0)
                FROM public.investment_transactions
                WHERE portfolio_id = ? AND instrument_id = ? AND status = 'CONFIRMED'
                  AND id <> ?
                  AND (trade_date < ? OR (trade_date = ? AND
                       (created_at < ? OR (created_at = ? AND id < ?))))
                """ + baselinePredicate;
        BigDecimal net = baselineAt == null
                ? jdbcTemplate.queryForObject(sql, BigDecimal.class,
                        transaction.getPortfolio().getId(), transaction.getInstrument().getId(),
                        transaction.getId(), tradeDate, tradeDate, java.sql.Timestamp.from(transaction.getCreatedAt()),
                        java.sql.Timestamp.from(transaction.getCreatedAt()), transaction.getId())
                : jdbcTemplate.queryForObject(sql, BigDecimal.class,
                        transaction.getPortfolio().getId(), transaction.getInstrument().getId(),
                        transaction.getId(), tradeDate, tradeDate, java.sql.Timestamp.from(transaction.getCreatedAt()),
                        java.sql.Timestamp.from(transaction.getCreatedAt()), transaction.getId(),
                        java.sql.Timestamp.from(baselineAt));
        return (legacyQuantity == null ? BigDecimal.ZERO : legacyQuantity)
                .add(net == null ? BigDecimal.ZERO : net).max(BigDecimal.ZERO);
    }

    private void appendCashCorrection(
            InvestmentTransaction transaction,
            Instant occurredAt,
            InvestmentTransactionSide previousSide,
            BigDecimal previousNetAmount,
            java.time.LocalDate previousSettlementDate,
            String correctionReason,
            boolean appendCorrectedImpact) {
        BigDecimal originalSignedAmount = previousSide == InvestmentTransactionSide.BUY
                ? previousNetAmount.negate() : previousNetAmount;
        jdbcTemplate.update("""
                INSERT INTO public.portfolio_cash_ledger_entries (
                    id, owner_id, portfolio_id, currency, entry_type, effective_date,
                    signed_amount, description, source_transaction_id,
                    source_account_id, destination_account_id, actor, reason, created_at
                )
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                ON CONFLICT DO NOTHING
                """,
                UUID.randomUUID(), transaction.getOwner().getId(), transaction.getPortfolio().getId(),
                transaction.getCurrency(),
                previousSide == InvestmentTransactionSide.BUY ? "INVESTMENT_BUY" : "INVESTMENT_SELL",
                previousSettlementDate, originalSignedAmount,
                "Original cash impact retained for correction audit",
                transaction.getId(),
                transaction.getSettlementAccount() == null || previousSide != InvestmentTransactionSide.BUY
                        ? null : transaction.getSettlementAccount().getId(),
                transaction.getSettlementAccount() == null || previousSide != InvestmentTransactionSide.SELL
                        ? null : transaction.getSettlementAccount().getId(),
                transaction.getOwner().getId().toString(),
                "Original transaction cash effect retained for audit",
                java.sql.Timestamp.from(transaction.getCreatedAt()));

        List<CashLedgerEntry> previousEntries = jdbcTemplate.query("""
                SELECT id, signed_amount, effective_date, source_account_id, destination_account_id
                FROM public.portfolio_cash_ledger_entries
                WHERE source_transaction_id = ?
                  AND entry_type IN ('INVESTMENT_BUY', 'INVESTMENT_SELL')
                ORDER BY created_at DESC, id DESC
                LIMIT 1
                """, (rs, row) -> new CashLedgerEntry(
                        rs.getObject("id", UUID.class), rs.getBigDecimal("signed_amount"),
                        rs.getObject("effective_date", java.time.LocalDate.class),
                        rs.getObject("source_account_id", UUID.class),
                        rs.getObject("destination_account_id", UUID.class)), transaction.getId());
        // The initial outbox event may still be pending. Materialize its original cash
        // effect now so a later event delivery cannot add it after the correction.
        UUID correctionGroupId = UUID.randomUUID();
        if (!previousEntries.isEmpty()) {
            CashLedgerEntry previous = previousEntries.get(0);
            jdbcTemplate.update("""
                    INSERT INTO public.portfolio_cash_ledger_entries (
                        id, owner_id, portfolio_id, currency, entry_type, effective_date,
                        signed_amount, description, source_transaction_id, source_account_id,
                        destination_account_id, reverses_entry_id, correction_group_id, actor, reason, created_at
                    )
                    VALUES (?, ?, ?, ?, 'REVERSAL', ?, ?, ?, NULL, ?, ?, ?, ?, ?, ?, ?)
                    """,
                    UUID.randomUUID(), transaction.getOwner().getId(), transaction.getPortfolio().getId(),
                    transaction.getCurrency(), previous.effectiveDate(), previous.signedAmount().negate(),
                    "Reversal of prior cash impact due to transaction correction",
                    previous.sourceAccountId(), previous.destinationAccountId(), previous.id(),
                    correctionGroupId, transaction.getOwner().getId().toString(), correctionReason,
                    java.sql.Timestamp.from(occurredAt));
        }
        if (!appendCorrectedImpact) {
            return;
        }
        BigDecimal signedAmount = transaction.getSide() == InvestmentTransactionSide.BUY
                ? transaction.getNetAmount().negate() : transaction.getNetAmount();
        jdbcTemplate.update("""
                INSERT INTO public.portfolio_cash_ledger_entries (
                    id, owner_id, portfolio_id, currency, entry_type, effective_date,
                    signed_amount, description, source_transaction_id, source_account_id,
                    destination_account_id, correction_group_id, actor, reason, created_at
                )
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """,
                UUID.randomUUID(), transaction.getOwner().getId(), transaction.getPortfolio().getId(),
                transaction.getCurrency(),
                transaction.getSide() == InvestmentTransactionSide.BUY ? "INVESTMENT_BUY" : "INVESTMENT_SELL",
                transaction.getSettlementDate(), signedAmount,
                "Corrected cash impact for investment transaction revision " + transaction.getRevision(),
                transaction.getId(),
                transaction.getSettlementAccount() == null || transaction.getSide() != InvestmentTransactionSide.BUY
                        ? null : transaction.getSettlementAccount().getId(),
                transaction.getSettlementAccount() == null || transaction.getSide() != InvestmentTransactionSide.SELL
                        ? null : transaction.getSettlementAccount().getId(),
                correctionGroupId, transaction.getOwner().getId().toString(),
                correctionReason, java.sql.Timestamp.from(occurredAt));
    }

    private record CashLedgerEntry(UUID id, BigDecimal signedAmount, java.time.LocalDate effectiveDate,
            UUID sourceAccountId, UUID destinationAccountId) { }

    private InvestmentTransactionAuditEntryResponse mapAudit(ResultSet rs) throws SQLException {
        return new InvestmentTransactionAuditEntryResponse(
                rs.getObject("id", UUID.class),
                rs.getObject("investment_transaction_id", UUID.class),
                rs.getInt("revision"), rs.getString("action"), rs.getString("actor"),
                rs.getString("reason"), rs.getTimestamp("occurred_at").toInstant(),
                rs.getString("before_values"), rs.getString("after_values"));
    }

    private boolean sameValues(
            InvestmentTransaction transaction,
            CorrectInvestmentTransactionRequest request,
            BigDecimal quantity,
            BigDecimal unitPrice,
            BigDecimal fees,
            BigDecimal grossAmount,
            BigDecimal netAmount) {
        return transaction.getSide() == request.side()
                && transaction.getQuantity().compareTo(quantity) == 0
                && transaction.getUnitPrice().compareTo(unitPrice) == 0
                && transaction.getFees().compareTo(fees) == 0
                && transaction.getGrossAmount().compareTo(grossAmount) == 0
                && transaction.getNetAmount().compareTo(netAmount) == 0
                && transaction.getTradeDate().equals(request.tradeDate())
                && transaction.getSettlementDate().equals(request.settlementDate())
                && transaction.getAllocationMethod() == request.allocationMethod();
    }

    private BigDecimal normalize(BigDecimal value, String field, boolean positive) {
        if (value == null || (positive ? value.signum() <= 0 : value.signum() < 0)) {
            throw new IllegalArgumentException(positive ? field + " must be positive" : field + " cannot be negative");
        }
        try {
            return value.setScale(SCALE, RoundingMode.UNNECESSARY);
        } catch (ArithmeticException exception) {
            throw new IllegalArgumentException(field + " cannot have more than 8 decimal places");
        }
    }

    private String valuesJson(InvestmentTransactionSide side, BigDecimal quantity, BigDecimal unitPrice,
            BigDecimal fees, BigDecimal gross, BigDecimal net, java.time.LocalDate tradeDate,
            java.time.LocalDate settlementDate, LotAllocationMethod allocationMethod) {
        return "{\"side\":\"" + side.name() + "\","
                + "\"quantity\":\"" + quantity.toPlainString() + "\","
                + "\"unitPrice\":\"" + unitPrice.toPlainString() + "\","
                + "\"fees\":\"" + fees.toPlainString() + "\","
                + "\"grossAmount\":\"" + gross.toPlainString() + "\","
                + "\"netAmount\":\"" + net.toPlainString() + "\","
                + "\"tradeDate\":\"" + tradeDate + "\","
                + "\"settlementDate\":\"" + settlementDate + "\","
                + "\"allocationMethod\":" + (allocationMethod == null ? "null" : "\""+allocationMethod.name()+"\"")
                + "}";
    }
}
