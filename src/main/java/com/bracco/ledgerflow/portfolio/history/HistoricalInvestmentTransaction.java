package com.bracco.ledgerflow.portfolio.history;

import java.math.BigDecimal;
import java.util.Currency;
import java.util.Locale;
import java.util.Objects;
import java.time.LocalDate;
import java.time.Instant;
import java.util.UUID;

/**
 * Confirmed investment trade facts plus immutable lot-allocation totals.
 * The engine applies the current position's long/short state to these facts;
 * repositories must not precompute position deltas from PortfolioPosition.
 */
public record HistoricalInvestmentTransaction(
        UUID id,
        UUID instrumentId,
        LocalDate effectiveDate,
        int orderingPriority,
        int sourceRevision,
        String currency,
        Side side,
        BigDecimal quantity,
        BigDecimal netAmount,
        BigDecimal longCostRemoved,
        BigDecimal shortProceeds,
        Instant sourceRecordedAt) implements HistoricalPositionEvent {

    public HistoricalInvestmentTransaction {
        Objects.requireNonNull(id, "Transaction id is required");
        Objects.requireNonNull(instrumentId, "Instrument id is required");
        Objects.requireNonNull(effectiveDate, "Trade effective date is required");
        Objects.requireNonNull(sourceRecordedAt, "Transaction source timestamp is required");
        if (sourceRevision < 1) {
            throw new IllegalArgumentException("Source revision must be positive");
        }
        currency = Objects.requireNonNull(currency, "Currency is required").trim().toUpperCase(Locale.ROOT);
        Currency.getInstance(currency);
        Objects.requireNonNull(side, "Transaction side is required");
        quantity = positive(quantity, "Transaction quantity");
        netAmount = positive(netAmount, "Transaction net amount");
        longCostRemoved = nonNegative(longCostRemoved, "Allocated long cost");
        shortProceeds = nonNegative(shortProceeds, "Allocated short proceeds");
    }

    private static BigDecimal positive(BigDecimal value, String name) {
        Objects.requireNonNull(value, name + " is required");
        if (value.signum() <= 0) {
            throw new IllegalArgumentException(name + " must be positive");
        }
        validateScale(value, name);
        return value;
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

    public enum Side {
        BUY,
        SELL
    }
}
