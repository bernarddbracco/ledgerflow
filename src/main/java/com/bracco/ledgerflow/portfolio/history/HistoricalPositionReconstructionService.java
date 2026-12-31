package com.bracco.ledgerflow.portfolio.history;

import com.bracco.ledgerflow.portfolio.ValuationPriceSelection;
import com.bracco.ledgerflow.portfolio.PortfolioRepository;
import com.bracco.ledgerflow.portfolio.PortfolioNotFoundException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Consumer;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Consistent, owner-scoped reconstruction boundary for one portfolio.
 * Different portfolios are deliberately orchestrated independently so callers
 * can apply bounded concurrency without sharing mutable calculation state.
 */
@Service
public class HistoricalPositionReconstructionService {
    private final PortfolioRepository portfolios;
    private final HistoricalPositionSourceRepository eventSources;
    private final HistoricalPriceSourceRepository priceSources;
    private final HistoricalPositionEngine engine;

    public HistoricalPositionReconstructionService(
            PortfolioRepository portfolios,
            HistoricalPositionSourceRepository eventSources,
            HistoricalPriceSourceRepository priceSources,
            HistoricalPositionEngine engine) {
        this.portfolios = portfolios;
        this.eventSources = eventSources;
        this.priceSources = priceSources;
        this.engine = engine;
    }

    /**
     * Reads all source facts under one repeatable-read view, replays them in Java,
     * and emits each daily position to a consumer. The consumer must not perform
     * writes in this read-only transaction; persistence is a separate publication
     * phase that consumes bounded batches after reconstruction.
     */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public ReconstructionResult reconstructPortfolio(
            UUID ownerId,
            UUID portfolioId,
            LocalDate fromDate,
            LocalDate toDate,
            ValuationPriceSelection.Policy pricePolicy,
            Consumer<DailyPositionSnapshot> snapshotConsumer) {
        Objects.requireNonNull(ownerId, "Owner id is required");
        Objects.requireNonNull(portfolioId, "Portfolio id is required");
        Objects.requireNonNull(toDate, "To date is required");
        Objects.requireNonNull(pricePolicy, "Price policy is required");
        Objects.requireNonNull(snapshotConsumer, "Snapshot consumer is required");
        if (toDate.isBefore(fromDate)) {
            throw new IllegalArgumentException("To date cannot precede from date");
        }

        portfolios.findByIdAndOwnerId(portfolioId, ownerId)
                .orElseThrow(() -> new PortfolioNotFoundException(portfolioId));

        List<HistoricalPositionEvent> events = new ArrayList<>();
        events.addAll(eventSources.loadLegacyOpeningMovements(ownerId, portfolioId, toDate));
        events.addAll(eventSources.loadConfirmedTransactions(ownerId, portfolioId, toDate));
        events.addAll(eventSources.loadFundIncomeMovements(ownerId, portfolioId, toDate));
        events.addAll(eventSources.loadBondPaymentMovements(ownerId, portfolioId, toDate));
        events.addAll(eventSources.loadListedAssetCorporateActionMovements(ownerId, portfolioId, toDate));
        List<HistoricalPriceObservation> prices =
                priceSources.loadPriceObservations(ownerId, portfolioId, toDate, pricePolicy);
        LocalDate effectiveFromDate = fromDate == null
                ? events.stream().map(HistoricalPositionEvent::effectiveDate).min(LocalDate::compareTo)
                        .orElse(toDate)
                : fromDate;
        if (effectiveFromDate.isAfter(toDate)) {
            throw new IllegalArgumentException("From date cannot be after the end date");
        }

        long[] snapshotsEmitted = {0};
        engine.reconstruct(events, prices, effectiveFromDate, toDate, pricePolicy, snapshot -> {
            snapshotConsumer.accept(snapshot);
            snapshotsEmitted[0]++;
        });
        return new ReconstructionResult(portfolioId, events.size(), prices.size(), snapshotsEmitted[0]);
    }



    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public ReconstructionResult reconstructInstrument(
            UUID ownerId, UUID portfolioId, UUID instrumentId, LocalDate fromDate, LocalDate toDate,
            ValuationPriceSelection.Policy pricePolicy, Consumer<DailyPositionSnapshot> snapshotConsumer) {
        Objects.requireNonNull(ownerId, "Owner id is required");
        Objects.requireNonNull(portfolioId, "Portfolio id is required");
        Objects.requireNonNull(instrumentId, "Instrument id is required");
        Objects.requireNonNull(toDate, "End date is required");
        Objects.requireNonNull(pricePolicy, "Price policy is required");
        Objects.requireNonNull(snapshotConsumer, "Snapshot consumer is required");
        portfolios.findByIdAndOwnerId(portfolioId, ownerId)
                .orElseThrow(() -> new PortfolioNotFoundException(portfolioId));

        List<HistoricalPositionEvent> allEvents = new ArrayList<>();
        allEvents.addAll(eventSources.loadLegacyOpeningMovements(ownerId, portfolioId, toDate));
        allEvents.addAll(eventSources.loadConfirmedTransactions(ownerId, portfolioId, toDate));
        allEvents.addAll(eventSources.loadFundIncomeMovements(ownerId, portfolioId, toDate));
        allEvents.addAll(eventSources.loadBondPaymentMovements(ownerId, portfolioId, toDate));
        allEvents.addAll(eventSources.loadListedAssetCorporateActionMovements(ownerId, portfolioId, toDate));
        List<HistoricalPositionEvent> events = allEvents.stream()
                .filter(event -> instrumentId.equals(event.instrumentId())).toList();
        List<HistoricalPriceObservation> prices = priceSources.loadPriceObservations(
                ownerId, portfolioId, toDate, pricePolicy).stream()
                .filter(price -> instrumentId.equals(price.instrumentId())).toList();
        LocalDate effectiveFromDate = fromDate == null
                ? events.stream().map(HistoricalPositionEvent::effectiveDate).min(LocalDate::compareTo).orElse(toDate)
                : fromDate;
        if (effectiveFromDate.isAfter(toDate)) {
            throw new IllegalArgumentException("From date cannot be after the end date");
        }
        long[] emitted = {0};
        engine.reconstruct(events, prices, effectiveFromDate, toDate, pricePolicy, snapshot -> {
            snapshotConsumer.accept(snapshot);
            emitted[0]++;
        });
        return new ReconstructionResult(portfolioId, events.size(), prices.size(), emitted[0]);
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public LocalDate findFirstSourceDate(UUID ownerId, UUID portfolioId, UUID instrumentId, LocalDate toDate) {
        Objects.requireNonNull(instrumentId, "Instrument id is required");
        portfolios.findByIdAndOwnerId(portfolioId, ownerId)
                .orElseThrow(() -> new PortfolioNotFoundException(portfolioId));
        List<HistoricalPositionEvent> events = new ArrayList<>();
        events.addAll(eventSources.loadLegacyOpeningMovements(ownerId, portfolioId, toDate));
        events.addAll(eventSources.loadConfirmedTransactions(ownerId, portfolioId, toDate));
        events.addAll(eventSources.loadFundIncomeMovements(ownerId, portfolioId, toDate));
        events.addAll(eventSources.loadBondPaymentMovements(ownerId, portfolioId, toDate));
        events.addAll(eventSources.loadListedAssetCorporateActionMovements(ownerId, portfolioId, toDate));
        return events.stream().filter(event -> instrumentId.equals(event.instrumentId()))
                .map(HistoricalPositionEvent::effectiveDate).min(LocalDate::compareTo).orElse(toDate);
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public LocalDate findFirstSourceDate(UUID ownerId, UUID portfolioId, LocalDate toDate) {
        Objects.requireNonNull(ownerId, "Owner id is required");
        Objects.requireNonNull(portfolioId, "Portfolio id is required");
        Objects.requireNonNull(toDate, "End date is required");
        portfolios.findByIdAndOwnerId(portfolioId, ownerId)
                .orElseThrow(() -> new PortfolioNotFoundException(portfolioId));
        List<HistoricalPositionEvent> events = new ArrayList<>();
        events.addAll(eventSources.loadLegacyOpeningMovements(ownerId, portfolioId, toDate));
        events.addAll(eventSources.loadConfirmedTransactions(ownerId, portfolioId, toDate));
        events.addAll(eventSources.loadFundIncomeMovements(ownerId, portfolioId, toDate));
        events.addAll(eventSources.loadBondPaymentMovements(ownerId, portfolioId, toDate));
        events.addAll(eventSources.loadListedAssetCorporateActionMovements(ownerId, portfolioId, toDate));
        return events.stream().map(HistoricalPositionEvent::effectiveDate)
                .min(LocalDate::compareTo).orElse(toDate);
    }

    public record ReconstructionResult(
            UUID portfolioId, int sourceEventCount, int priceObservationCount, long snapshotsEmitted) {
    }
}
