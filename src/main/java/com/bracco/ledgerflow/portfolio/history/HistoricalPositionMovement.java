package com.bracco.ledgerflow.portfolio.history;

import java.math.BigDecimal;
import java.util.Currency;
import java.util.Objects;
import java.util.Locale;
import java.util.UUID;
import java.time.Instant;
import java.time.LocalDate;

/**
 * A normalized, portfolio-scoped financial effect used by historical replay.
 *
 * <p>Adapters are responsible for resolving the source event's applicable
 * recognition date and for translating its already-recorded financial facts
 * into signed position deltas. This type deliberately does not infer accounting
 * rules from an event's name or PU.</p>
 */
public record HistoricalPositionMovement(
        UUID id,
        UUID instrumentId,
        LocalDate effectiveDate,
        int orderingPriority,
        int sourceRevision,
        String currency,
        MovementKind kind,
        BigDecimal quantityDelta,
        BigDecimal costBasisDelta,
        BigDecimal purchaseAmount,
        BigDecimal saleAmount,
        BigDecimal interestIncome,
        BigDecimal principalReturned,
        BigDecimal otherCashDistribution,
        BigDecimal realizedPnlDelta,
        Instant sourceRecordedAt) implements HistoricalPositionEvent {

    public HistoricalPositionMovement(
            UUID id, UUID instrumentId, LocalDate effectiveDate, int orderingPriority,
            int sourceRevision, String currency, MovementKind kind,
            BigDecimal quantityDelta, BigDecimal costBasisDelta,
            BigDecimal purchaseAmount, BigDecimal saleAmount,
            BigDecimal interestIncome, BigDecimal principalReturned,
            BigDecimal otherCashDistribution, BigDecimal realizedPnlDelta) {
        this(id, instrumentId, effectiveDate, orderingPriority, sourceRevision, currency, kind,
                quantityDelta, costBasisDelta, purchaseAmount, saleAmount, interestIncome,
                principalReturned, otherCashDistribution, realizedPnlDelta, Instant.EPOCH);
    }

    public HistoricalPositionMovement {
        Objects.requireNonNull(id, "Movement id is required");
        Objects.requireNonNull(instrumentId, "Instrument id is required");
        Objects.requireNonNull(effectiveDate, "Effective date is required");
        if (sourceRevision < 1) {
            throw new IllegalArgumentException("Source revision must be positive");
        }
        currency = Objects.requireNonNull(currency, "Currency is required").trim().toUpperCase(Locale.ROOT);
        Currency.getInstance(currency);
        Objects.requireNonNull(kind, "Movement kind is required");
        quantityDelta = Objects.requireNonNull(quantityDelta, "Quantity delta is required");
        costBasisDelta = Objects.requireNonNull(costBasisDelta, "Cost basis delta is required");
        purchaseAmount = nonNegative(purchaseAmount, "Purchase amount");
        saleAmount = nonNegative(saleAmount, "Sale amount");
        interestIncome = nonNegative(interestIncome, "Interest income");
        principalReturned = nonNegative(principalReturned, "Principal returned");
        otherCashDistribution = nonNegative(otherCashDistribution, "Other cash distribution");
        Objects.requireNonNull(realizedPnlDelta, "Realized P&L delta is required");
        Objects.requireNonNull(sourceRecordedAt, "Source recorded-at timestamp is required");
        validateScale(quantityDelta, "Quantity delta");
        validateScale(costBasisDelta, "Cost basis delta");
        validateScale(realizedPnlDelta, "Realized P&L delta");
    }

    private static BigDecimal nonNegative(BigDecimal value, String name) {
        Objects.requireNonNull(value, name + " is required");
        if (value.signum() < 0) {
            throw new IllegalArgumentException(name + " cannot be negative");
        }
        validateScale(value, name);
        return value;
    }

    private static void validateScale(BigDecimal value, String name) {
        if (value.scale() > 8 || value.precision() - value.scale() > 16) {
            throw new IllegalArgumentException(name + " must fit numeric(24,8)");
        }
    }

    public enum MovementKind {
        PURCHASE,
        SALE,
        FUND_INTEREST,
        FUND_AMORTIZATION,
        BOND_PAYMENT,
        CASH_DISTRIBUTION,
        CORPORATE_ACTION,
        CAPITAL_REDUCTION,
        OTHER
    }
}
