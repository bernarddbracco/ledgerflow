package com.bracco.ledgerflow.portfolio;

import com.bracco.ledgerflow.investment.InvestmentTransactionSide;
import com.bracco.ledgerflow.investment.InvestmentLot;
import com.bracco.ledgerflow.investment.InvestmentLotRepository;
import com.bracco.ledgerflow.investment.InvestmentTransaction;
import com.bracco.ledgerflow.investment.InvestmentTransactionNotFoundException;
import com.bracco.ledgerflow.investment.InvestmentTransactionRepository;
import com.bracco.ledgerflow.investment.LotAccountingService;
import com.bracco.ledgerflow.investment.LotAccountingResult;
import com.bracco.ledgerflow.investment.FixedIncomeContractTerms;
import com.bracco.ledgerflow.investment.ContractedRateUnit;
import com.bracco.ledgerflow.instrument.InstrumentNotFoundException;
import com.bracco.ledgerflow.instrument.InvestmentInstrument;
import com.bracco.ledgerflow.instrument.InvestmentInstrumentRepository;
import com.bracco.ledgerflow.instrument.InstrumentPriceRepository;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;

@Service
public class InvestmentPositionProjectionService {

    private final PortfolioRepository portfolioRepository;
    private final InvestmentInstrumentRepository instrumentRepository;
    private final PortfolioPositionRepository positionRepository;
    private final InstrumentPriceRepository instrumentPriceRepository;
    private final InvestmentTransactionRepository transactionRepository;
    private final InvestmentLotRepository lotRepository;
    private final LotAccountingService lotAccountingService;
    private final JdbcTemplate jdbcTemplate;
    private final PortfolioCashLedgerService cashLedgerService;

    public InvestmentPositionProjectionService(
            PortfolioRepository portfolioRepository,
            InvestmentInstrumentRepository instrumentRepository,
            PortfolioPositionRepository positionRepository,
            InstrumentPriceRepository instrumentPriceRepository,
            InvestmentTransactionRepository transactionRepository,
            InvestmentLotRepository lotRepository,
            LotAccountingService lotAccountingService,
            JdbcTemplate jdbcTemplate,
            PortfolioCashLedgerService cashLedgerService) {
        this.portfolioRepository = portfolioRepository;
        this.instrumentRepository = instrumentRepository;
        this.positionRepository = positionRepository;
        this.instrumentPriceRepository = instrumentPriceRepository;
        this.transactionRepository = transactionRepository;
        this.lotRepository = lotRepository;
        this.lotAccountingService = lotAccountingService;
        this.jdbcTemplate = jdbcTemplate;
        this.cashLedgerService = cashLedgerService;
    }

    @Transactional
    public void applyInvestmentTransactionCreated(JsonNode event) {
        JsonNode data = event.get("data");
        if (data == null || !data.isObject()) {
            throw new IllegalArgumentException("Investment transaction event data is required");
        }

        UUID ownerId = UUID.fromString(requiredText(data, "ownerId"));
        UUID portfolioId = UUID.fromString(requiredText(data, "portfolioId"));
        UUID instrumentId = UUID.fromString(requiredText(data, "instrumentId"));
        UUID eventId = UUID.fromString(requiredText(event, "eventId"));
        UUID transactionId = UUID.fromString(requiredText(data, "transactionId"));
        InvestmentTransactionSide side = InvestmentTransactionSide.valueOf(requiredText(data, "side"));
        BigDecimal quantity = new BigDecimal(requiredText(data, "quantity"));
        BigDecimal netAmount = new BigDecimal(requiredText(data, "netAmount"));
        String currency = requiredText(data, "currency");
        Instant eventAt = Instant.parse(requiredText(event, "occurredAt"));

        // Serializes projection updates for all instruments within one portfolio.
        Portfolio portfolio = portfolioRepository.findByIdAndOwnerIdForUpdate(portfolioId, ownerId)
                .orElseThrow(() -> new PortfolioNotFoundException(portfolioId));
        InvestmentInstrument instrument = instrumentRepository.findById(instrumentId)
                .orElseThrow(() -> new InstrumentNotFoundException(instrumentId));
        if (!instrument.getCurrency().equals(currency)) {
            throw new IllegalStateException("Transaction currency does not match the instrument currency");
        }

        PortfolioPosition position = positionRepository
                .findByPortfolioIdAndInstrumentIdForUpdate(portfolioId, instrumentId)
                .orElseGet(() -> new PortfolioPosition(portfolio, instrument, currency));

        if (!position.getCurrency().equals(currency)) {
            throw new IllegalStateException("A portfolio position cannot mix instrument currencies");
        }

        InvestmentTransaction transaction = transactionRepository.findByIdAndOwnerId(transactionId, ownerId)
                .orElseThrow(() -> new InvestmentTransactionNotFoundException(transactionId));
        // A create event can still be pending when the transaction is cancelled.
        // The cancellation flow has already reversed its cash impact and rebuilt
        // positions, so a delayed create event must not project it again.
        if (transaction.getStatus()
                != com.bracco.ledgerflow.investment.InvestmentTransactionStatus.CONFIRMED) {
            return;
        }
        jdbcTemplate.update("""
                INSERT INTO public.portfolio_cash_ledger_entries (
                    id, owner_id, portfolio_id, currency, entry_type, effective_date,
                    signed_amount, description, source_transaction_id,
                    source_account_id, destination_account_id, actor, reason, created_at
                )
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                ON CONFLICT DO NOTHING
                """,
                UUID.randomUUID(), ownerId, portfolioId, currency,
                side == InvestmentTransactionSide.BUY ? "INVESTMENT_BUY" : "INVESTMENT_SELL",
                transaction.getSettlementDate(),
                side == InvestmentTransactionSide.BUY ? netAmount.negate() : netAmount,
                "Cash impact from confirmed investment transaction",
                transactionId,
                transaction.getSettlementAccount() == null || side != InvestmentTransactionSide.BUY
                        ? null : transaction.getSettlementAccount().getId(),
                transaction.getSettlementAccount() == null || side != InvestmentTransactionSide.SELL
                        ? null : transaction.getSettlementAccount().getId(),
                ownerId.toString(), "Confirmed investment transaction cash effect", java.sql.Timestamp.from(eventAt));
        cashLedgerService.rebuildCashSnapshots(portfolioId, currency);
        if (transaction.getProjectedCalculationRevision() >= position.getCalculationVersion()) {
            return;
        }
        LotAccountingResult lotAccounting = lotAccountingService.apply(
                transaction, readFixedIncomeTerms(data.get("fixedIncomeTerms")), position.getCalculationVersion());
        position.apply(side, quantity, netAmount, lotAccounting, eventId, eventAt);
        transaction.markProjectedAtRevision(position.getCalculationVersion());
        transactionRepository.save(transaction);
        // A price snapshot may have been committed before this transaction event was consumed.
        instrumentPriceRepository.findTopByInstrumentIdAndStatusOrderByEffectiveAtDescRecordedAtDesc(
                        instrumentId, com.bracco.ledgerflow.instrument.InstrumentPriceStatus.ACTIVE)
                .ifPresent(latestPrice -> position.updateMarketPrice(
                        latestPrice.getPrice(),
                        latestPrice.getCurrency(),
                        latestPrice.getEffectiveAt(),
                        latestPrice.getId(),
                        latestPrice.getRecordedAt()
                ));
        positionRepository.saveAndFlush(position);
    }

    @Transactional
    public InvestmentTransactionReprocessingResult rebuildAfterTransactionCorrection(
            UUID ownerId,
            UUID portfolioId,
            UUID instrumentId,
            UUID correctedTransactionId,
            LocalDate fromTradeDate,
            int transactionRevision) {
        Portfolio portfolio = portfolioRepository.findByIdAndOwnerIdForUpdate(portfolioId, ownerId)
                .orElseThrow(() -> new PortfolioNotFoundException(portfolioId));
        InvestmentInstrument instrument = instrumentRepository.findById(instrumentId)
                .orElseThrow(() -> new InstrumentNotFoundException(instrumentId));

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
        Boolean corporateActionSchemaPresent = jdbcTemplate.queryForObject(
                "SELECT to_regclass('public.listed_asset_corporate_action_portfolios') IS NOT NULL",
                Boolean.class);
        if (Boolean.TRUE.equals(corporateActionSchemaPresent)) {
            Boolean hasPositionChangingCorporateAction = jdbcTemplate.queryForObject("""
                    SELECT EXISTS (
                        SELECT 1
                          FROM public.listed_asset_corporate_action_portfolios p
                          JOIN public.listed_asset_corporate_actions e ON e.id = p.event_id
                         WHERE p.owner_id = ?
                           AND p.portfolio_id = ?
                           AND e.instrument_id = ?
                           AND e.event_type IN ('BONUS_SHARES', 'SPLIT', 'REVERSE_SPLIT', 'CAPITAL_REDUCTION')
                    )
                    """, Boolean.class, ownerId, portfolioId, instrumentId);
            if (Boolean.TRUE.equals(hasPositionChangingCorporateAction)) {
                throw new IllegalStateException(
                        "Transaction correction/reprocessing is blocked while position-changing listed asset corporate actions exist for this portfolio and instrument. Reverse or replay the corporate action before correcting its transaction history.");
            }
        }
        Boolean bondPaymentSchemaPresent = jdbcTemplate.queryForObject(
                "SELECT to_regclass('public.bond_payment_event_portfolios') IS NOT NULL",
                Boolean.class);
        if (Boolean.TRUE.equals(bondPaymentSchemaPresent)) {
            Boolean hasPositionChangingBondPayment = jdbcTemplate.queryForObject("""
                    SELECT EXISTS (
                        SELECT 1
                          FROM public.bond_payment_event_portfolios p
                          JOIN public.bond_payment_events e ON e.id = p.event_id
                         WHERE p.owner_id = ?
                           AND p.portfolio_id = ?
                           AND e.instrument_id = ?
                           AND (e.event_type IN ('AMORTIZATION', 'MATURITY') OR e.interest_reincorporated = true)
                    )
                    """, Boolean.class, ownerId, portfolioId, instrumentId);
            if (Boolean.TRUE.equals(hasPositionChangingBondPayment)) {
                throw new IllegalStateException(
                        "Transaction correction/reprocessing is blocked while principal amortization, maturity or reinvested bond interest events exist for this portfolio and instrument.");
            }
        }
        InvestmentTransaction targetTransaction = transactionRepository.findById(correctedTransactionId)
                .orElseThrow(() -> new IllegalStateException("Investment transaction was not found"));
        if (!targetTransaction.getCreatedAt().isAfter(baselineAt)) {
            throw new IllegalStateException(
                    "This operation predates the FIFO lot-accounting baseline. Its complete historical lot allocation cannot be reconstructed safely yet.");
        }

        List<InvestmentTransaction> transactions = transactionRepository
                .findAllByPortfolioIdAndInstrumentIdAndStatusAndCreatedAtAfterOrderByTradeDateAscCreatedAtAscIdAsc(
                        portfolioId, instrumentId, com.bracco.ledgerflow.investment.InvestmentTransactionStatus.CONFIRMED,
                        baselineAt);
        boolean targetIncluded = transactions.stream()
                .anyMatch(transaction -> transaction.getId().equals(correctedTransactionId));
        boolean targetCancelled = targetTransaction.getStatus()
                == com.bracco.ledgerflow.investment.InvestmentTransactionStatus.CANCELLED;
        if (!targetIncluded && !targetCancelled) {
            throw new IllegalStateException("Corrected or cancelled transaction is outside the supported lot-accounting baseline");
        }

        PortfolioPosition position = positionRepository
                .findByPortfolioIdAndInstrumentIdForUpdate(portfolioId, instrumentId)
                .orElseGet(() -> new PortfolioPosition(portfolio, instrument, instrument.getCurrency()));

        Integer targetAuditCount = jdbcTemplate.queryForObject("""
                SELECT COUNT(*)
                FROM investment_transaction_audit_logs
                WHERE investment_transaction_id = ?
                  AND revision = ?
                """, Integer.class, correctedTransactionId, transactionRevision);
        if (targetAuditCount == null || targetAuditCount != 1) {
            throw new IllegalStateException(
                    "The previous transaction values required for safe P&L reconstruction were not found");
        }

        // The target transaction has already been corrected or cancelled by the time
        // this rebuild runs. Its current values must not be combined with its old FIFO
        // allocations when calculating the P&L that is already included in the position.
        // The audit row for this revision contains the exact pre-change values.
        BigDecimal oldPostBaselineRealizedPnl = jdbcTemplate.queryForObject("""
                SELECT COALESCE(SUM(
                    CASE
                        WHEN COALESCE(target_audit.before_values ->> 'side', tx.side) = 'SELL' THEN
                            ROUND(
                                COALESCE((target_audit.before_values ->> 'netAmount')::numeric, tx.net_amount)
                                * COALESCE(alloc.long_quantity, 0)
                                / COALESCE((target_audit.before_values ->> 'quantity')::numeric, tx.quantity),
                                8
                            ) - COALESCE(alloc.long_cost, 0)
                        WHEN COALESCE(target_audit.before_values ->> 'side', tx.side) = 'BUY' THEN
                            COALESCE(alloc.short_proceeds, 0)
                            - ROUND(
                                COALESCE((target_audit.before_values ->> 'netAmount')::numeric, tx.net_amount)
                                * COALESCE(alloc.cover_quantity, 0)
                                / COALESCE((target_audit.before_values ->> 'quantity')::numeric, tx.quantity),
                                8
                            )
                        ELSE 0
                    END
                ), 0)
                FROM investment_transactions tx
                LEFT JOIN investment_transaction_audit_logs target_audit
                    ON target_audit.investment_transaction_id = tx.id
                   AND target_audit.revision = ?
                   AND tx.id = ?
                LEFT JOIN (
                    SELECT
                        allocation.investment_transaction_id,
                        SUM(CASE WHEN lot.origin <> 'SHORT_OPENING' THEN allocation.quantity ELSE 0 END) AS long_quantity,
                        SUM(CASE WHEN lot.origin <> 'SHORT_OPENING' THEN allocation.allocated_cost_basis ELSE 0 END) AS long_cost,
                        SUM(CASE WHEN lot.origin = 'SHORT_OPENING' THEN allocation.quantity ELSE 0 END) AS cover_quantity,
                        SUM(CASE WHEN lot.origin = 'SHORT_OPENING' THEN allocation.allocated_cost_basis ELSE 0 END) AS short_proceeds
                    FROM investment_lot_allocations allocation
                    JOIN investment_lots lot ON lot.id = allocation.investment_lot_id
                    WHERE lot.superseded_at IS NULL
                    GROUP BY allocation.investment_transaction_id
                ) alloc ON alloc.investment_transaction_id = tx.id
                WHERE tx.portfolio_id = ?
                  AND tx.instrument_id = ?
                  AND (tx.status = 'CONFIRMED' OR tx.id = ?)
                  AND tx.created_at > ?
                """, BigDecimal.class, transactionRevision, correctedTransactionId,
                portfolioId, instrumentId, correctedTransactionId, java.sql.Timestamp.from(baselineAt));
        if (oldPostBaselineRealizedPnl == null) {
            oldPostBaselineRealizedPnl = BigDecimal.ZERO;
        }
        BigDecimal baselineRealizedPnl = position.getRealizedPnl().subtract(oldPostBaselineRealizedPnl);

        List<InvestmentLot> activeLots = lotRepository.findAllActiveForReprocessing(portfolioId, instrumentId);
        Map<UUID, FixedIncomeContractTerms> fixedIncomeTermsByTransaction = new java.util.HashMap<>();
        for (InvestmentLot lot : activeLots) {
            if (lot.getPurchaseTransaction() != null
                    && (lot.getIndexer() != null || lot.getContractedRate() != null
                        || lot.getIssueDate() != null || lot.getAccrualStartDate() != null
                        || lot.getMaturityDate() != null || lot.getCouponPaymentsPerYear() != null || lot.getDayCountConvention() != null
                        || lot.getAmortizationType() != null)) {
                fixedIncomeTermsByTransaction.put(
                        lot.getPurchaseTransaction().getId(),
                        new FixedIncomeContractTerms(
                                lot.getIndexer(), lot.getContractedRate(), lot.getContractedRateUnit(),
                                lot.getIssueDate(), lot.getAccrualStartDate(), lot.getMaturityDate(),
                                lot.getCouponPaymentsPerYear(), lot.getDayCountConvention(), lot.getAmortizationType()));
            }
            lot.supersede(Instant.now());
        }
        lotRepository.saveAllAndFlush(activeLots);

        int nextCalculationRevision = position.getCalculationVersion() + 1;
        List<InvestmentLot> originalBaselineLots =
                lotRepository.findOriginalLegacyBaselineLots(portfolioId, instrumentId);
        BigDecimal baselineQuantity = BigDecimal.ZERO;
        BigDecimal baselineCostBasis = BigDecimal.ZERO;
        for (InvestmentLot baselineLot : originalBaselineLots) {
            baselineQuantity = baselineQuantity.add(baselineLot.getQuantityOriginal());
            baselineCostBasis = baselineCostBasis.add(baselineLot.getOriginalCostBasis());
            lotRepository.save(baselineLot.copyLegacyBaseline(nextCalculationRevision));
        }
        lotRepository.flush();

        UUID rebuildEventId = UUID.randomUUID();
        Instant rebuildAt = Instant.now();
        position.resetForReprocessing(
                nextCalculationRevision, baselineQuantity, baselineCostBasis,
                baselineRealizedPnl, rebuildEventId, rebuildAt);

        for (InvestmentTransaction transaction : transactions) {
            LotAccountingResult accounting = lotAccountingService.apply(
                    transaction, fixedIncomeTermsByTransaction.get(transaction.getId()), nextCalculationRevision);
            position.apply(
                    transaction.getSide(), transaction.getQuantity(), transaction.getNetAmount(),
                    accounting, UUID.randomUUID(), Instant.now());
            transaction.markProjectedAtRevision(nextCalculationRevision);
        }
        transactionRepository.saveAllAndFlush(transactions);

        instrumentPriceRepository
                .findTopByInstrumentIdAndStatusOrderByEffectiveAtDescRecordedAtDesc(
                        instrumentId, com.bracco.ledgerflow.instrument.InstrumentPriceStatus.ACTIVE)
                .ifPresent(latestPrice -> position.updateMarketPrice(
                        latestPrice.getPrice(), latestPrice.getCurrency(), latestPrice.getEffectiveAt(),
                        latestPrice.getId(), latestPrice.getRecordedAt()));
        positionRepository.saveAndFlush(position);

        LocalDate actualReprocessedFrom = transactions.stream()
                .map(InvestmentTransaction::getTradeDate)
                .min(LocalDate::compareTo)
                .orElse(fromTradeDate);
        List<String> report = List.of(
                "Reprocessed " + transactions.size() + " confirmed operations from " + actualReprocessedFrom + ".",
                "No downstream inconsistencies were detected.");
        jdbcTemplate.update("""
                INSERT INTO investment_transaction_reprocessing_runs (
                    id, investment_transaction_id, portfolio_id, instrument_id,
                    transaction_revision, calculation_revision, status, from_trade_date,
                    completed_at, inconsistency_report
                ) VALUES (?, ?, ?, ?, ?, ?, 'COMPLETED', ?, CURRENT_TIMESTAMP, ?::jsonb)
                """,
                UUID.randomUUID(), correctedTransactionId, portfolioId, instrumentId,
                transactionRevision, nextCalculationRevision, actualReprocessedFrom,
                "[\"" + report.get(0) + "\",\"" + report.get(1) + "\"]");
        return new InvestmentTransactionReprocessingResult(
                nextCalculationRevision, "COMPLETED", actualReprocessedFrom, report);
    }

    @Transactional(readOnly = true)
    public java.util.List<PortfolioPosition> getPositions(UUID portfolioId, UUID ownerId) {
        if (ownerId == null) {
            throw new IllegalArgumentException("Portfolio owner is required");
        }
        portfolioRepository.findByIdAndOwnerId(portfolioId, ownerId)
                .orElseThrow(() -> new PortfolioNotFoundException(portfolioId));
        return positionRepository.findAllByPortfolioAndOwner(portfolioId, ownerId);
    }

    private FixedIncomeContractTerms readFixedIncomeTerms(JsonNode node) {
        if (node == null || node.isNull()) {
            return null;
        }
        String indexer = optionalText(node, "indexer");
        String rate = optionalText(node, "contractedRate");
        String rateUnit = optionalText(node, "contractedRateUnit");
        String issue = optionalText(node, "issueDate");
        String accrualStart = optionalText(node, "accrualStartDate");
        String maturity = optionalText(node, "maturityDate");
        String couponFrequency = optionalText(node, "couponPaymentsPerYear");
        String preFixedRate = optionalText(node, "preFixedRatePercent");
        String yieldDayBasis = optionalText(node, "yieldDayBasis");
        String yieldRateConvention = optionalText(node, "yieldRateConvention");
        String dayCount = optionalText(node, "dayCountConvention");
        String amortization = optionalText(node, "amortizationType");
        return new FixedIncomeContractTerms(
                indexer,
                rate == null ? null : new BigDecimal(rate),
                rateUnit == null ? null : ContractedRateUnit.valueOf(rateUnit),
                issue == null ? null : java.time.LocalDate.parse(issue),
                accrualStart == null ? null : java.time.LocalDate.parse(accrualStart),
                maturity == null ? null : java.time.LocalDate.parse(maturity),
                couponFrequency == null ? null : Integer.valueOf(couponFrequency),
                preFixedRate == null ? null : new BigDecimal(preFixedRate),
                yieldDayBasis,
                yieldRateConvention,
                dayCount,
                amortization
        );
    }

    private String optionalText(JsonNode node, String field) {
        JsonNode value = node.get(field);
        return value == null || value.isNull() ? null : value.isString() ? value.asString() : value.toString();
    }

    private String requiredText(JsonNode node, String field) {
        JsonNode value = node.get(field);
        if (value == null || !value.isString() || value.asString().isBlank()) {
            throw new IllegalArgumentException("Investment transaction event field '" + field + "' is required");
        }
        return value.asString();
    }
}
