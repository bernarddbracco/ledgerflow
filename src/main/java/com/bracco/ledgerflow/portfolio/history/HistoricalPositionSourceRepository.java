package com.bracco.ledgerflow.portfolio.history;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.Instant;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * Read-only adapters from persisted financial source records to replay facts.
 * SQL selects and groups immutable allocation facts; all position arithmetic
 * remains in HistoricalPositionEngine.
 */
@Repository
public class HistoricalPositionSourceRepository {
    private static final int TRANSACTION_ORDERING_PRIORITY = 100;
    private static final BigDecimal ZERO = BigDecimal.ZERO.setScale(8);

    private final JdbcTemplate jdbcTemplate;

    public HistoricalPositionSourceRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    /**
     * Loads confirmed trades through the requested date, including their
     * latest persisted lot-allocation revision. Earlier trades are intentionally
     * included so the engine can seed the opening state for a partial backfill.
     *
     * <p>Position recognition follows trade_date, matching the existing
     * transaction correction/reprocessing order. Cash recognition remains
     * settlement_date in the separate cash ledger.</p>
     */
    public List<HistoricalInvestmentTransaction> loadConfirmedTransactions(
            UUID ownerId, UUID portfolioId, LocalDate throughDate) {
        Objects.requireNonNull(ownerId, "Owner id is required");
        Objects.requireNonNull(portfolioId, "Portfolio id is required");
        Objects.requireNonNull(throughDate, "Through date is required");

        return List.copyOf(jdbcTemplate.query("""
                WITH latest_allocation_revision AS (
                    SELECT a.investment_transaction_id,
                           MAX(a.calculation_revision) AS calculation_revision
                      FROM public.investment_lot_allocations a
                      JOIN public.investment_transactions tx
                        ON tx.id = a.investment_transaction_id
                     WHERE tx.owner_id = ?
                       AND tx.portfolio_id = ?
                     GROUP BY a.investment_transaction_id
                ),
                allocation_totals AS (
                    SELECT a.investment_transaction_id,
                           COALESCE(SUM(a.allocated_cost_basis)
                               FILTER (WHERE l.origin <> 'SHORT_OPENING'), 0) AS long_cost_removed,
                           COALESCE(SUM(a.allocated_cost_basis)
                               FILTER (WHERE l.origin = 'SHORT_OPENING'), 0) AS covered_short_proceeds
                      FROM public.investment_lot_allocations a
                      JOIN latest_allocation_revision latest
                        ON latest.investment_transaction_id = a.investment_transaction_id
                       AND latest.calculation_revision = a.calculation_revision
                      JOIN public.investment_lots l ON l.id = a.investment_lot_id
                     GROUP BY a.investment_transaction_id
                ),
                latest_short_opening_revision AS (
                    SELECT l.short_opening_transaction_id,
                           MAX(l.calculation_revision) AS calculation_revision
                      FROM public.investment_lots l
                     WHERE l.origin = 'SHORT_OPENING'
                       AND l.short_opening_transaction_id IS NOT NULL
                     GROUP BY l.short_opening_transaction_id
                ),
                short_opening_proceeds AS (
                    SELECT l.short_opening_transaction_id AS transaction_id,
                           COALESCE(SUM(l.original_cost_basis), 0) AS short_proceeds
                      FROM public.investment_lots l
                      JOIN latest_short_opening_revision latest
                        ON latest.short_opening_transaction_id = l.short_opening_transaction_id
                       AND latest.calculation_revision = l.calculation_revision
                     WHERE l.origin = 'SHORT_OPENING'
                     GROUP BY l.short_opening_transaction_id
                )
                SELECT tx.id,
                       tx.instrument_id,
                       tx.trade_date,
                       tx.side,
                       tx.quantity,
                       tx.net_amount,
                       tx.currency,
                       tx.revision,
                       tx.created_at,
                       COALESCE(alloc.long_cost_removed, 0) AS long_cost_removed,
                       COALESCE(alloc.covered_short_proceeds, 0) AS covered_short_proceeds,
                       COALESCE(shorts.short_proceeds, 0) AS short_opening_proceeds
                  FROM public.investment_transactions tx
                  LEFT JOIN allocation_totals alloc
                    ON alloc.investment_transaction_id = tx.id
                  LEFT JOIN short_opening_proceeds shorts
                    ON shorts.transaction_id = tx.id
                 WHERE tx.owner_id = ?
                   AND tx.portfolio_id = ?
                   AND tx.status = 'CONFIRMED'
                   AND tx.trade_date <= ?
                 ORDER BY tx.trade_date ASC, tx.created_at ASC, tx.id ASC
                """, (rs, rowNumber) -> {
                    HistoricalInvestmentTransaction.Side side =
                            HistoricalInvestmentTransaction.Side.valueOf(rs.getString("side"));
                    BigDecimal longCostRemoved = side == HistoricalInvestmentTransaction.Side.SELL
                            ? rs.getBigDecimal("long_cost_removed") : ZERO;
                    BigDecimal shortProceeds = side == HistoricalInvestmentTransaction.Side.BUY
                            ? rs.getBigDecimal("covered_short_proceeds")
                            : rs.getBigDecimal("short_opening_proceeds");
                    return new HistoricalInvestmentTransaction(
                            rs.getObject("id", UUID.class),
                            rs.getObject("instrument_id", UUID.class),
                            rs.getObject("trade_date", LocalDate.class),
                            TRANSACTION_ORDERING_PRIORITY,
                            rs.getInt("revision"),
                            rs.getString("currency"),
                            side,
                            rs.getBigDecimal("quantity"),
                            rs.getBigDecimal("net_amount"),
                            longCostRemoved,
                            shortProceeds,
                            rs.getTimestamp("created_at").toInstant());
                }, ownerId, portfolioId, ownerId, portfolioId, throughDate));
    }
    /**
     * Legacy opening lots are the historical starting balance for instruments
     * that predate the transaction ledger. Only original root baselines are
     * included; copied baselines created during transaction reprocessing are
     * excluded through baseline_lot_id.
     */
    public List<HistoricalPositionMovement> loadLegacyOpeningMovements(
            UUID ownerId, UUID portfolioId, LocalDate throughDate) {
        Objects.requireNonNull(ownerId, "Owner id is required");
        Objects.requireNonNull(portfolioId, "Portfolio id is required");
        Objects.requireNonNull(throughDate, "Through date is required");
        return List.copyOf(jdbcTemplate.query("""
                SELECT l.id, l.instrument_id, l.acquisition_date, l.quantity_original,
                       l.original_cost_basis, l.calculation_revision, l.created_at,
                       i.currency
                  FROM public.investment_lots l
                  JOIN public.investment_instruments i ON i.id = l.instrument_id
                 WHERE l.owner_id = ? AND l.portfolio_id = ?
                   AND l.origin = 'LEGACY_OPENING'
                   AND l.baseline_lot_id IS NULL
                   AND l.acquisition_date <= ?
                 ORDER BY l.acquisition_date, l.created_at, l.id
                """, (rs, rowNumber) -> new HistoricalPositionMovement(
                rs.getObject("id", UUID.class),
                rs.getObject("instrument_id", UUID.class),
                rs.getObject("acquisition_date", LocalDate.class),
                90,
                Math.max(1, rs.getInt("calculation_revision")),
                rs.getString("currency"),
                HistoricalPositionMovement.MovementKind.OTHER,
                rs.getBigDecimal("quantity_original"),
                rs.getBigDecimal("original_cost_basis"),
                ZERO, ZERO, ZERO, ZERO, ZERO, ZERO,
                rs.getTimestamp("created_at").toInstant()),
                ownerId, portfolioId, throughDate));
    }

    /**
     * Fund distributions are recognized in the position history on payment date.
     * Record date determines the persisted entitlement allocation; payment date
     * determines when principal is returned and interest is received.
     */
    public List<HistoricalPositionMovement> loadFundIncomeMovements(
            UUID ownerId, UUID portfolioId, LocalDate throughDate) {
        Objects.requireNonNull(ownerId, "Owner id is required");
        Objects.requireNonNull(portfolioId, "Portfolio id is required");
        Objects.requireNonNull(throughDate, "Through date is required");
        return List.copyOf(jdbcTemplate.query("""
                SELECT ep.id AS portfolio_event_id, e.id AS event_id, e.instrument_id,
                       e.currency, e.event_type, e.payment_date, e.created_at,
                       ep.interest_amount, ep.amortization_amount,
                       COALESCE(SUM(la.cost_basis_after - la.cost_basis_before), 0) AS cost_basis_delta
                  FROM public.fund_income_event_portfolios ep
                  JOIN public.fund_income_events e ON e.id = ep.event_id
                  LEFT JOIN public.fund_income_event_lot_allocations la
                    ON la.event_portfolio_id = ep.id
                 WHERE ep.owner_id = ? AND ep.portfolio_id = ?
                   AND e.payment_date <= ?
                 GROUP BY ep.id, e.id, e.instrument_id, e.currency, e.event_type,
                          e.payment_date, e.created_at, ep.interest_amount, ep.amortization_amount
                 ORDER BY e.payment_date, e.created_at, ep.id
                """, (rs, rowNumber) -> {
                    BigDecimal interest = rs.getBigDecimal("interest_amount");
                    BigDecimal principal = rs.getBigDecimal("amortization_amount");
                    BigDecimal costDelta = rs.getBigDecimal("cost_basis_delta");
                    HistoricalPositionMovement.MovementKind kind = principal.signum() > 0
                            ? HistoricalPositionMovement.MovementKind.FUND_AMORTIZATION
                            : HistoricalPositionMovement.MovementKind.FUND_INTEREST;
                    return new HistoricalPositionMovement(
                            rs.getObject("portfolio_event_id", UUID.class),
                            rs.getObject("instrument_id", UUID.class),
                            rs.getObject("payment_date", LocalDate.class),
                            30, 1, rs.getString("currency"), kind,
                            ZERO, costDelta, ZERO, ZERO, interest, principal, ZERO, ZERO,
                            rs.getTimestamp("created_at").toInstant());
                }, ownerId, portfolioId, throughDate));
    }

    /**
     * Bond events use their payment date for both income and principal/quantity
     * recognition. Coupon PU is never interpreted as a market quote.
     */
    public List<HistoricalPositionMovement> loadBondPaymentMovements(
            UUID ownerId, UUID portfolioId, LocalDate throughDate) {
        Objects.requireNonNull(ownerId, "Owner id is required");
        Objects.requireNonNull(portfolioId, "Portfolio id is required");
        Objects.requireNonNull(throughDate, "Through date is required");
        return List.copyOf(jdbcTemplate.query("""
                SELECT ep.id AS portfolio_event_id, e.instrument_id, e.currency,
                       e.event_type, e.interest_reincorporated, e.payment_date, e.created_at,
                       ep.interest_amount, ep.principal_amortized_amount,
                       ep.principal_redeemed_amount, ep.realized_loss,
                       ep.quantity_after - ep.quantity_before AS quantity_delta,
                       ep.cost_basis_after - ep.cost_basis_before AS cost_basis_delta
                  FROM public.bond_payment_event_portfolios ep
                  JOIN public.bond_payment_events e ON e.id = ep.event_id
                 WHERE ep.owner_id = ? AND ep.portfolio_id = ?
                   AND e.payment_date <= ?
                 ORDER BY e.payment_date, e.created_at, ep.id
                """, (rs, rowNumber) -> {
                    BigDecimal interest = rs.getBigDecimal("interest_amount");
                    boolean reincorporated = rs.getBoolean("interest_reincorporated");
                    BigDecimal principal = rs.getBigDecimal("principal_amortized_amount")
                            .add(rs.getBigDecimal("principal_redeemed_amount"));
                    BigDecimal cashInterest = reincorporated ? ZERO : interest;
                    return new HistoricalPositionMovement(
                            rs.getObject("portfolio_event_id", UUID.class),
                            rs.getObject("instrument_id", UUID.class),
                            rs.getObject("payment_date", LocalDate.class),
                            20, 1, rs.getString("currency"),
                            HistoricalPositionMovement.MovementKind.BOND_PAYMENT,
                            rs.getBigDecimal("quantity_delta"),
                            rs.getBigDecimal("cost_basis_delta"),
                            ZERO, ZERO, cashInterest, principal, ZERO,
                            rs.getBigDecimal("realized_loss").negate(),
                            rs.getTimestamp("created_at").toInstant());
                }, ownerId, portfolioId, throughDate));
    }

    /**
     * Listed-asset corporate actions can have two distinct recognition dates:
     * ex-date for entitlement/position changes and payment date for cash.
     * Subscription rights are excluded from the underlying position until
     * actually exercised, when the resulting investment transaction is replayed.
     */
    public List<HistoricalPositionMovement> loadListedAssetCorporateActionMovements(
            UUID ownerId, UUID portfolioId, LocalDate throughDate) {
        Objects.requireNonNull(ownerId, "Owner id is required");
        Objects.requireNonNull(portfolioId, "Portfolio id is required");
        Objects.requireNonNull(throughDate, "Through date is required");
        List<HistoricalPositionMovement> result = new java.util.ArrayList<>();
        jdbcTemplate.query("""
                SELECT ep.id AS portfolio_event_id, e.id AS event_id, e.instrument_id,
                       e.event_type, e.ex_date, e.payment_date, e.currency,
                       e.interest_amount_per_unit, ep.eligible_quantity,
                       ep.gross_amount, ep.tax_amount,
                       ep.quantity_after - ep.quantity_before AS quantity_delta,
                       ep.cost_basis_after - ep.cost_basis_before AS cost_basis_delta,
                       e.created_at
                  FROM public.listed_asset_corporate_action_portfolios ep
                  JOIN public.listed_asset_corporate_actions e ON e.id = ep.event_id
                 WHERE ep.owner_id = ? AND ep.portfolio_id = ?
                   AND e.ex_date <= ?
                 ORDER BY e.ex_date, e.created_at, ep.id
                """, rs -> {
            UUID portfolioEventId = rs.getObject("portfolio_event_id", UUID.class);
            UUID eventId = rs.getObject("event_id", UUID.class);
            UUID instrumentId = rs.getObject("instrument_id", UUID.class);
            String eventType = rs.getString("event_type");
            String currency = rs.getString("currency");
            Instant recordedAt = rs.getTimestamp("created_at").toInstant();
            LocalDate exDate = rs.getObject("ex_date", LocalDate.class);
            LocalDate paymentDate = rs.getObject("payment_date", LocalDate.class);
            BigDecimal eligibleQuantity = rs.getBigDecimal("eligible_quantity");
            BigDecimal gross = rs.getBigDecimal("gross_amount");
            BigDecimal interestPerUnit = rs.getBigDecimal("interest_amount_per_unit");
            BigDecimal interest = interestPerUnit == null ? ZERO
                    : interestPerUnit.multiply(eligibleQuantity).setScale(8, java.math.RoundingMode.HALF_UP);
            boolean changesPosition = List.of("BONUS_SHARES", "SPLIT", "REVERSE_SPLIT", "CAPITAL_REDUCTION")
                    .contains(eventType);
            if (changesPosition) {
                result.add(new HistoricalPositionMovement(
                        componentId(portfolioEventId, "position"), instrumentId, exDate,
                        10, 1, currency,
                        HistoricalPositionMovement.MovementKind.CORPORATE_ACTION,
                        rs.getBigDecimal("quantity_delta"), rs.getBigDecimal("cost_basis_delta"),
                        ZERO, ZERO, ZERO, ZERO, ZERO, ZERO, recordedAt));
            }
            boolean cashEvent = List.of("DIVIDEND", "JCP", "BONUS_CASH", "CAPITAL_REDUCTION")
                    .contains(eventType);
            if (cashEvent && paymentDate != null && !paymentDate.isAfter(throughDate)) {
                // Preserve gross entitlement here; tax is a separate cash-ledger movement.
                BigDecimal grossDistribution = gross;
                BigDecimal interestCash = "JCP".equals(eventType) ? grossDistribution
                        : "CAPITAL_REDUCTION".equals(eventType) ? interest.min(grossDistribution) : ZERO;
                BigDecimal principalCash = "CAPITAL_REDUCTION".equals(eventType)
                        ? grossDistribution.subtract(interestCash) : ZERO;
                BigDecimal otherCash = ("DIVIDEND".equals(eventType) || "BONUS_CASH".equals(eventType))
                        ? grossDistribution : ZERO;
                result.add(new HistoricalPositionMovement(
                        componentId(portfolioEventId, "cash"), instrumentId, paymentDate,
                        40, 1, currency,
                        "CAPITAL_REDUCTION".equals(eventType)
                                ? HistoricalPositionMovement.MovementKind.CAPITAL_REDUCTION
                                : HistoricalPositionMovement.MovementKind.CASH_DISTRIBUTION,
                        ZERO, ZERO, ZERO, ZERO, interestCash, principalCash, otherCash, ZERO, recordedAt));
            }
        }, ownerId, portfolioId, throughDate);
        return List.copyOf(result);
    }

    private UUID componentId(UUID sourceId, String component) {
        return UUID.nameUUIDFromBytes((sourceId + ":" + component).getBytes(StandardCharsets.UTF_8));
    }

}
