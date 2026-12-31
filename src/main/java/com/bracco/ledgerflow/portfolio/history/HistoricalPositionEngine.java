package com.bracco.ledgerflow.portfolio.history;

import com.bracco.ledgerflow.portfolio.PortfolioSnapshotQualityStatus;
import com.bracco.ledgerflow.portfolio.ValuationPriceSelection;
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
import org.springframework.stereotype.Component;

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
@Component
public class HistoricalPositionEngine {
    private static final int SCALE = 8;
    private static final BigDecimal ZERO = BigDecimal.ZERO.setScale(SCALE);
    private static final Comparator<HistoricalPositionEvent> MOVEMENT_ORDER =
            Comparator.comparing(HistoricalPositionEvent::effectiveDate)
                    .thenComparingInt(HistoricalPositionEvent::orderingPriority)
                    .thenComparing(HistoricalPositionEvent::sourceRecordedAt)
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
            List<? extends HistoricalPositionEvent> sourceMovements,
            List<HistoricalPriceObservation> sourcePrices,
            LocalDate fromDate,
            LocalDate toDate,
            Consumer<DailyPositionSnapshot> snapshotConsumer) {
        reconstruct(sourceMovements, sourcePrices, fromDate, toDate,
                ValuationPriceSelection.Policy.PREFER_PERSONAL, snapshotConsumer);
    }

    public void reconstruct(
            List<? extends HistoricalPositionEvent> sourceMovements,
            List<HistoricalPriceObservation> sourcePrices,
            LocalDate fromDate,
            LocalDate toDate,
            ValuationPriceSelection.Policy pricePolicy,
            Consumer<DailyPositionSnapshot> snapshotConsumer) {

        Objects.requireNonNull(sourceMovements, "Movements are required");
        Objects.requireNonNull(pricePolicy, "Price selection policy is required");
        Objects.requireNonNull(sourcePrices, "Price observations are required");
        Objects.requireNonNull(fromDate, "From date is required");
        Objects.requireNonNull(toDate, "To date is required");
        Objects.requireNonNull(snapshotConsumer, "Snapshot consumer is required");
        if (toDate.isBefore(fromDate)) {
            throw new IllegalArgumentException("To date cannot precede from date");
        }

        // ArrayList is intentional: after loading a portfolio's bounded source
        // window, replay is a sequential scan over a stable, sorted collection.
        List<HistoricalPositionEvent> movements = new ArrayList<>(sourceMovements);
        movements.sort(MOVEMENT_ORDER);
        Set<UUID> movementIds = new HashSet<>();
        for (HistoricalPositionEvent movement : movements) {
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
                HistoricalPositionEvent movement = movements.get(movementIndex++);
                PositionState state = states.computeIfAbsent(
                        movement.instrumentId(), ignored -> new PositionState(movement.currency(), movement.instrumentId()));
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
                        pricesByInstrument.get(instrumentId), date, state.currency, pricePolicy);
                snapshotConsumer.accept(toSnapshot(instrumentId, date, state,
                        dailyFlows.getOrDefault(instrumentId, new DailyFlows()), price));
            }
            date = date.plusDays(1);
        }
    }

    private HistoricalPriceObservation resolvePrice(
            List<HistoricalPriceObservation> observations, LocalDate asOf, String currency,
            ValuationPriceSelection.Policy policy) {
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
        HistoricalPriceObservation personal = latestPrice(observations, candidate, currency,
                HistoricalPriceObservation.SourceType.PERSONAL);
        HistoricalPriceObservation official = latestPrice(observations, candidate, currency,
                HistoricalPriceObservation.SourceType.OFFICIAL);
        if (personal == null && official == null) {
            return latestPrice(observations, candidate, currency, HistoricalPriceObservation.SourceType.OTHER);
        }
        return switch (policy) {
            case OFFICIAL_ONLY -> official;
            case PERSONAL_ONLY -> personal;
            case PREFER_PERSONAL -> personal != null ? personal : official;
        };
    }

    private HistoricalPriceObservation latestPrice(
            List<HistoricalPriceObservation> observations, int candidate, String currency,
            HistoricalPriceObservation.SourceType sourceType) {
        for (int index = candidate; index >= 0; index--) {
            HistoricalPriceObservation observation = observations.get(index);
            if (observation.currency().equals(currency) && observation.sourceType() == sourceType) {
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
        boolean weekend = date.getDayOfWeek() == java.time.DayOfWeek.SATURDAY
                || date.getDayOfWeek() == java.time.DayOfWeek.SUNDAY;
        PortfolioSnapshotQualityStatus quality = price == null
                ? PortfolioSnapshotQualityStatus.PARTIAL
                : price.referenceDate().equals(date) || weekend
                        ? PortfolioSnapshotQualityStatus.COMPLETE
                        : PortfolioSnapshotQualityStatus.CARRIED_FORWARD;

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
                price == null ? null : price.source(),
                price == null ? null : price.effectiveAt(),
                price == null ? null : price.recordedAt(), quality,
                state.sourceEventCount, state.lastSourceEventId, state.sourceEventFingerprint);
    }

    private static final class PositionState {
        private final String currency;
        private BigDecimal quantity = ZERO;
        private BigDecimal costBasis = ZERO;
        private BigDecimal realizedPnl = ZERO;
        private int sourceEventCount;
        private UUID lastSourceEventId;
        private String sourceEventFingerprint;

        private PositionState(String currency, UUID instrumentId) {
            this.currency = currency;
            this.sourceEventFingerprint = sha256("ledgerflow-position-source-v1|" + instrumentId + "|" + currency);
        }

        private void apply(HistoricalPositionEvent event) {
            if (event instanceof HistoricalPositionMovement movement) {
                applyDeltas(movement.quantityDelta(), movement.costBasisDelta(),
                        movement.realizedPnlDelta(), movement.instrumentId());
                recordSource(movement);
                return;
            }
            if (event instanceof HistoricalInvestmentTransaction transaction) {
                applyTransaction(transaction);
                recordSource(transaction);
                return;
            }
            throw new IllegalArgumentException("Unsupported historical position event: " + event.getClass());
        }

        private void recordSource(HistoricalPositionEvent event) {
            String details;
            if (event instanceof HistoricalPositionMovement movement) {
                details = String.join("|", movement.kind().name(),
                        movement.quantityDelta().toPlainString(), movement.costBasisDelta().toPlainString(),
                        movement.purchaseAmount().toPlainString(), movement.saleAmount().toPlainString(),
                        movement.interestIncome().toPlainString(), movement.principalReturned().toPlainString(),
                        movement.otherCashDistribution().toPlainString(), movement.realizedPnlDelta().toPlainString());
            } else if (event instanceof HistoricalInvestmentTransaction transaction) {
                details = String.join("|", transaction.side().name(), transaction.quantity().toPlainString(),
                        transaction.netAmount().toPlainString(), transaction.longCostRemoved().toPlainString(),
                        transaction.shortProceeds().toPlainString());
            } else {
                throw new IllegalArgumentException("Unsupported historical source event: " + event.getClass());
            }
            String canonical = sourceEventFingerprint + "|" + event.id() + "|" + event.sourceRevision()
                    + "|" + event.effectiveDate() + "|" + event.orderingPriority() + "|"
                    + event.currency() + "|" + event.sourceRecordedAt() + "|" + details;
            sourceEventFingerprint = sha256(canonical);
            sourceEventCount++;
            lastSourceEventId = event.id();
        }

        private String sha256(String value) {
            try {
                return java.util.HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256")
                        .digest(value.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
            } catch (java.security.NoSuchAlgorithmException impossible) {
                throw new IllegalStateException("SHA-256 is not available", impossible);
            }
        }

        private void applyTransaction(HistoricalInvestmentTransaction transaction) {
            BigDecimal transactionQuantity = transaction.quantity();
            BigDecimal netAmount = transaction.netAmount();
            if (transaction.side() == HistoricalInvestmentTransaction.Side.BUY) {
                if (quantity.signum() >= 0) {
                    if (transaction.shortProceeds().signum() > 0 || transaction.longCostRemoved().signum() > 0) {
                        throw new IllegalStateException("A purchase against a non-short position has unexpected lot allocations");
                    }
                    applyDeltas(transactionQuantity, netAmount, ZERO, transaction.instrumentId());
                    return;
                }

                if (transaction.longCostRemoved().signum() > 0) {
                    throw new IllegalStateException("A short-covering purchase cannot remove long-lot cost");
                }
                BigDecimal shortQuantity = quantity.abs();
                BigDecimal coveredQuantity = transactionQuantity.min(shortQuantity);
                BigDecimal coverCost = proportionalAmount(netAmount, coveredQuantity, transactionQuantity);
                BigDecimal coverProceeds = transaction.shortProceeds();
                if (coveredQuantity.signum() > 0 && costBasis.signum() > 0 && coverProceeds.signum() == 0) {
                    throw new IllegalStateException("A short cover is missing its immutable lot-proceeds allocation");
                }
                if (coverProceeds.compareTo(costBasis) > 0) {
                    throw new IllegalStateException("Allocated short proceeds exceed the open short position");
                }
                realizedPnl = realizedPnl.add(coverProceeds.subtract(coverCost));
                BigDecimal remainingShortQuantity = shortQuantity.subtract(coveredQuantity);
                BigDecimal excessBuyQuantity = transactionQuantity.subtract(coveredQuantity);
                if (remainingShortQuantity.signum() > 0) {
                    quantity = remainingShortQuantity.negate();
                    costBasis = costBasis.subtract(coverProceeds);
                } else if (excessBuyQuantity.signum() > 0) {
                    if (coverProceeds.compareTo(costBasis) != 0) {
                        throw new IllegalStateException("A fully covered short must consume its complete proceeds basis");
                    }
                    quantity = excessBuyQuantity;
                    costBasis = netAmount.subtract(coverCost);
                } else {
                    if (coverProceeds.compareTo(costBasis) != 0) {
                        throw new IllegalStateException("A fully covered short must consume its complete proceeds basis");
                    }
                    quantity = ZERO;
                    costBasis = ZERO;
                }
                validatePosition(transaction.instrumentId());
                return;
            }

            BigDecimal availableLong = quantity.max(ZERO);
            BigDecimal longQuantitySold = transactionQuantity.min(availableLong);
            BigDecimal shortQuantityOpened = transactionQuantity.subtract(longQuantitySold);
            BigDecimal longProceeds = proportionalAmount(netAmount, longQuantitySold, transactionQuantity);
            BigDecimal longCostRemoved = transaction.longCostRemoved();
            if (longCostRemoved.compareTo(costBasis) > 0) {
                throw new IllegalStateException("Allocated long cost exceeds the current position cost basis");
            }
            if (shortQuantityOpened.signum() == 0 && transaction.shortProceeds().signum() > 0) {
                throw new IllegalStateException("A sale without a short opening has unexpected short proceeds");
            }
            if (shortQuantityOpened.signum() > 0) {
                if (transaction.shortProceeds().signum() == 0) {
                    throw new IllegalStateException("A short opening must have its persisted short-proceeds allocation");
                }
                BigDecimal expectedShortProceeds = proportionalAmount(
                        netAmount, shortQuantityOpened, transactionQuantity);
                if (transaction.shortProceeds().compareTo(expectedShortProceeds) != 0) {
                    throw new IllegalStateException("Persisted short-opening proceeds do not reconcile to trade net amount");
                }
            }
            if (longQuantitySold.compareTo(availableLong) == 0
                    && availableLong.signum() > 0
                    && longCostRemoved.compareTo(costBasis) != 0) {
                throw new IllegalStateException("Closing all long units must remove the complete long cost basis");
            }

            BigDecimal remainingLongQuantity = availableLong.subtract(longQuantitySold);
            if (remainingLongQuantity.signum() > 0) {
                quantity = remainingLongQuantity;
                costBasis = costBasis.subtract(longCostRemoved);
            } else if (shortQuantityOpened.signum() > 0) {
                BigDecimal existingShortQuantity = quantity.signum() < 0 ? quantity.abs() : ZERO;
                BigDecimal existingShortProceeds = quantity.signum() < 0 ? costBasis : ZERO;
                quantity = existingShortQuantity.add(shortQuantityOpened).negate();
                costBasis = existingShortProceeds.add(transaction.shortProceeds());
            } else {
                quantity = ZERO;
                costBasis = ZERO;
            }
            realizedPnl = realizedPnl.add(longProceeds.subtract(longCostRemoved));
            validatePosition(transaction.instrumentId());
        }

        private void applyDeltas(
                BigDecimal quantityDelta,
                BigDecimal costBasisDelta,
                BigDecimal realizedPnlDelta,
                UUID instrumentId) {
            quantity = quantity.add(quantityDelta);
            costBasis = costBasis.add(costBasisDelta);
            realizedPnl = realizedPnl.add(realizedPnlDelta);
            validatePosition(instrumentId);
        }

        private void validatePosition(UUID instrumentId) {
            if (costBasis.signum() < 0 || (quantity.signum() == 0 && costBasis.signum() > 0)) {
                throw new IllegalStateException(
                        "Historical movement creates a negative or unbalanced position for instrument " + instrumentId);
            }
        }

        private BigDecimal proportionalAmount(BigDecimal total, BigDecimal part, BigDecimal whole) {
            if (part.signum() == 0) {
                return ZERO;
            }
            if (part.compareTo(whole) == 0) {
                return total;
            }
            return total.multiply(part).divide(whole, SCALE, RoundingMode.HALF_UP);
        }
    }

    private static final class DailyFlows {
        private BigDecimal purchaseAmount = ZERO;
        private BigDecimal saleAmount = ZERO;
        private BigDecimal interestIncome = ZERO;
        private BigDecimal principalReturned = ZERO;
        private BigDecimal otherCashDistributions = ZERO;

        private void apply(HistoricalPositionEvent event) {
            if (event instanceof HistoricalPositionMovement movement) {
                purchaseAmount = purchaseAmount.add(movement.purchaseAmount());
                saleAmount = saleAmount.add(movement.saleAmount());
                interestIncome = interestIncome.add(movement.interestIncome());
                principalReturned = principalReturned.add(movement.principalReturned());
                otherCashDistributions = otherCashDistributions.add(movement.otherCashDistribution());
            } else if (event instanceof HistoricalInvestmentTransaction transaction) {
                if (transaction.side() == HistoricalInvestmentTransaction.Side.BUY) {
                    purchaseAmount = purchaseAmount.add(transaction.netAmount());
                } else {
                    saleAmount = saleAmount.add(transaction.netAmount());
                }
            }
        }
    }
}
