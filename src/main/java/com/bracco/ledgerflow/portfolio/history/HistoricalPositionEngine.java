package com.bracco.ledgerflow.portfolio.history;

import com.bracco.ledgerflow.portfolio.PortfolioSnapshotQualityStatus;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * Deterministic, in-memory historical position replay.
 *
 * <p>The engine is deliberately independent from JPA and SQL. Repository
 * adapters load immutable source facts and normalize them into movements;
 * this class performs the arithmetic and emits daily results. It does not
 * read PortfolioPosition as a historical source of truth.</p>
 *
 * <p>One invocation represents one portfolio. Different portfolios can be
 * processed concurrently by an orchestrator, while events inside a portfolio
 * are replayed in deterministic chronological order.</p>
 */
public class HistoricalPositionEngine {
    private static final int SCALE = 8;
    private static final BigDecimal ZERO = BigDecimal.ZERO.setScale(SCALE);
    private static final Comparator<HistoricalPositionMovement> MOVEMENT_ORDER =
            Comparator.comparing(HistoricalPositionMovement::effectiveDate)
                    .thenComparingInt(HistoricalPositionMovement::orderingPriority)
                    .thenComparing(movement -> movement.id().toString());
    private static final Comparator<HistoricalPriceObservation> PRICE_ORDER =
            Comparator.comparing(HistoricalPriceObservation::referenceDate)
                    .thenComparing(HistoricalPriceObservation::recordedAt)
                    .thenComparing(price -> price.id().toString());

    /**
     * Reconstructs every calendar date in the inclusive range. Instruments are
     * emitted from their first known movement onward, including after a position
     * is fully closed. The consumer should persist bounded batches rather than
     * accumulating all emitted snapshots for large histories.
     *
     * <p>Movements before {@code fromDate} seed opening state but do not
     * contribute to daily flow fields inside the requested range.</p>
     */
    public void reconstruct(
            List<HistoricalPositionMovement> sourceMovements,
            List<HistoricalPriceObservation> sourcePrices,
            LocalDate fromDate,
            LocalDate toDate,
            Consumer<DailyPositionSnapshot> snapshotConsumer) {

        Objects.requireNonNull(sourceMovements, "Movements are required");
        Objects.requireNonNull(sourcePrices, "Price observations are required");
        Objects.requireNonNull(fromDate, "From date is required");
        Objects.requireNonNull(toDate, "To date is required");
        Objects.requireNonNull(snapshotConsumer, "Snapshot consumer is required");
        if (toDate.isBefore(fromDate)) {
            throw new IllegalArgumentException("To date cannot precede from date");
        }

        // ArrayList is intentional: after loading a portfolio's bounded source
        // window, replay is a sequential scan over a stable, sorted collection.
        List<HistoricalPositionMovement> movements = new ArrayList<>(sourceMovements);
        movements.sort(MOVEMENT_ORDER);
        Set<UUID> movementIds = new HashSet<>();
        for (HistoricalPositionMovement movement : movements) {
            if (!movementIds.add(movement.id())) {
                throw new IllegalArgumentException("Duplicate historical movement id: " + movement.id());
            }
        }

        Map<UUID, List<HistoricalPriceObservation>> pricesByInstrument = new HashMap<>();
        for (HistoricalPriceObservation price : sourcePrices) {
            pricesByInstrument.computeIfAbsent(price.instrumentId(), ignored -> new ArrayList<>()).add(price);
        }
        pricesByInstrument.values().forEach(values -> values.sort(PRICE_ORDER));

        Map<UUID, PositionState> states = new HashMap<>();
        int movementIndex = 0;
        LocalDate date = fromDate;
        while (!date.isAfter(toDate)) {
            Map<UUID, DailyFlows> dailyFlows = new HashMap<>();
            while (movementIndex < movements.size()
                    && !movements.get(movementIndex).effectiveDate().isAfter(date)) {
                HistoricalPositionMovement movement = movements.get(movementIndex++);
                PositionState state = states.computeIfAbsent(
                        movement.instrumentId(), ignored -> new PositionState(movement.currency()));
                if (!state.currency.equals(movement.currency())) {
                    throw new IllegalArgumentException(
                            "An instrument cannot mix currencies in one portfolio history: "
                                    + movement.instrumentId());
                }
                state.apply(movement);
                if (movement.effectiveDate().equals(date)) {
                    dailyFlows.computeIfAbsent(movement.instrumentId(), ignored -> new DailyFlows())
                            .apply(movement);
                }
            }

            List<UUID> instrumentIds = new ArrayList<>(states.keySet());
            instrumentIds.sort(Comparator.comparing(UUID::toString));
            for (UUID instrumentId : instrumentIds) {
                PositionState state = states.get(instrumentId);
                HistoricalPriceObservation price = resolvePrice(
                        pricesByInstrument.get(instrumentId), date, state.currency);
                snapshotConsumer.accept(toSnapshot(instrumentId, date, state,
                        dailyFlows.getOrDefault(instrumentId, new DailyFlows()), price));
            }
            date = date.plusDays(1);
        }
    }

    private HistoricalPriceObservation resolvePrice(
            List<HistoricalPriceObservation> observations, LocalDate asOf, String currency) {
        if (observations == null || observations.isEmpty()) {
            return null;
        }
        int low = 0;
        int high = observations.size() - 1;
        int candidate = -1;
        while (low <= high) {
            int middle = (low + high) >>> 1;
            if (!observations.get(middle).referenceDate().isAfter(asOf)) {
                candidate = middle;
                low = middle + 1;
            } else {
                high = middle - 1;
            }
        }
        for (int index = candidate; index >= 0; index--) {
            HistoricalPriceObservation observation = observations.get(index);
            if (observation.currency().equals(currency)) {
                return observation;
            }
        }
        return null;
    }

    private DailyPositionSnapshot toSnapshot(
            UUID instrumentId,
            LocalDate date,
            PositionState state,
            DailyFlows flows,
            HistoricalPriceObservation price) {
        BigDecimal quantity = state.quantity.setScale(SCALE, RoundingMode.HALF_UP);
        BigDecimal costBasis = state.costBasis.setScale(SCALE, RoundingMode.HALF_UP);
        BigDecimal averageCost = quantity.signum() == 0
                ? ZERO
                : costBasis.divide(quantity.abs(), SCALE, RoundingMode.HALF_UP);
        BigDecimal marketValue = price == null
                ? null
                : quantity.multiply(price.price()).setScale(SCALE, RoundingMode.HALF_UP);
        BigDecimal unrealizedPnl = marketValue == null
                ? null
                : (quantity.signum() < 0 ? costBasis.add(marketValue) : marketValue.subtract(costBasis))
                        .setScale(SCALE, RoundingMode.HALF_UP);
        BigDecimal distributions = flows.interestIncome.add(flows.principalReturned)
                .add(flows.otherCashDistributions).setScale(SCALE, RoundingMode.HALF_UP);
        // A carried-forward quote is useful for display but is not marked COMPLETE:
        // the market-data freshness policy has not yet been established.
        PortfolioSnapshotQualityStatus quality = price != null && price.referenceDate().equals(date)
                ? PortfolioSnapshotQualityStatus.COMPLETE
                : PortfolioSnapshotQualityStatus.PARTIAL;

        return new DailyPositionSnapshot(
                instrumentId, date, state.currency, quantity, averageCost, costBasis,
                price == null ? null : price.price(), marketValue,
                state.realizedPnl.setScale(SCALE, RoundingMode.HALF_UP), unrealizedPnl,
                flows.purchaseAmount.setScale(SCALE, RoundingMode.HALF_UP),
                flows.saleAmount.setScale(SCALE, RoundingMode.HALF_UP),
                flows.interestIncome.setScale(SCALE, RoundingMode.HALF_UP),
                flows.principalReturned.setScale(SCALE, RoundingMode.HALF_UP),
                flows.otherCashDistributions.setScale(SCALE, RoundingMode.HALF_UP),
                distributions, price == null ? null : price.id(),
                price == null ? null : price.referenceDate(),
                price == null ? null : price.source(), quality);
    }

    private static final class PositionState {
        private final String currency;
        private BigDecimal quantity = ZERO;
        private BigDecimal costBasis = ZERO;
        private BigDecimal realizedPnl = ZERO;

        private PositionState(String currency) {
            this.currency = currency;
        }

        private void apply(HistoricalPositionMovement movement) {
            BigDecimal nextQuantity = quantity.add(movement.quantityDelta());
            BigDecimal nextCostBasis = costBasis.add(movement.costBasisDelta());
            if (nextCostBasis.signum() < 0
                    || (nextQuantity.signum() == 0 && nextCostBasis.signum() > 0)) {
                throw new IllegalStateException(
                        "Historical movement creates a negative or unbalanced position for instrument "
                                + movement.instrumentId());
            }
            quantity = nextQuantity;
            costBasis = nextCostBasis;
            realizedPnl = realizedPnl.add(movement.realizedPnlDelta());
        }
    }

    private static final class DailyFlows {
        private BigDecimal purchaseAmount = ZERO;
        private BigDecimal saleAmount = ZERO;
        private BigDecimal interestIncome = ZERO;
        private BigDecimal principalReturned = ZERO;
        private BigDecimal otherCashDistributions = ZERO;

        private void apply(HistoricalPositionMovement movement) {
            purchaseAmount = purchaseAmount.add(movement.purchaseAmount());
            saleAmount = saleAmount.add(movement.saleAmount());
            interestIncome = interestIncome.add(movement.interestIncome());
            principalReturned = principalReturned.add(movement.principalReturned());
            otherCashDistributions = otherCashDistributions.add(movement.otherCashDistribution());
        }
    }
}
