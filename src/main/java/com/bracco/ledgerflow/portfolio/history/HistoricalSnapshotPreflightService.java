package com.bracco.ledgerflow.portfolio.history;

import com.bracco.ledgerflow.portfolio.ValuationPriceSelection;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Price-coverage preview. Until exchange-specific holiday calendars are
 * available, weekdays without an observation are explicitly reported as
 * unverified candidates, never asserted to be missing trading-day quotes.
 */
@Service
public class HistoricalSnapshotPreflightService {
    private static final int MAX_DATES_PER_INSTRUMENT = 250;

    private final HistoricalPositionSourceRepository eventSources;
    private final HistoricalPriceSourceRepository priceSources;
    private final com.bracco.ledgerflow.portfolio.PortfolioRepository portfolios;

    public HistoricalSnapshotPreflightService(
            HistoricalPositionSourceRepository eventSources,
            HistoricalPriceSourceRepository priceSources,
            com.bracco.ledgerflow.portfolio.PortfolioRepository portfolios) {
        this.eventSources = eventSources;
        this.priceSources = priceSources;
        this.portfolios = portfolios;
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public PreflightResult inspect(UUID ownerId, UUID portfolioId, LocalDate endDate) {
        if (ownerId == null || portfolioId == null || endDate == null) {
            throw new IllegalArgumentException("Portfolio and end date are required for price preflight");
        }
        if (endDate.isAfter(LocalDate.now(java.time.ZoneId.of("America/Sao_Paulo")))) {
            throw new IllegalArgumentException("Snapshot end date cannot be in the future");
        }
        portfolios.findByIdAndOwnerId(portfolioId, ownerId)
                .orElseThrow(() -> new com.bracco.ledgerflow.portfolio.PortfolioNotFoundException(portfolioId));

        List<HistoricalPositionEvent> events = new ArrayList<>();
        events.addAll(eventSources.loadLegacyOpeningMovements(ownerId, portfolioId, endDate));
        events.addAll(eventSources.loadConfirmedTransactions(ownerId, portfolioId, endDate));
        events.addAll(eventSources.loadFundIncomeMovements(ownerId, portfolioId, endDate));
        events.addAll(eventSources.loadBondPaymentMovements(ownerId, portfolioId, endDate));
        events.addAll(eventSources.loadListedAssetCorporateActionMovements(ownerId, portfolioId, endDate));
        List<HistoricalPriceObservation> prices = priceSources.loadPriceObservations(
                ownerId, portfolioId, endDate, ValuationPriceSelection.Policy.PREFER_PERSONAL);

        Map<UUID, LocalDate> firstPositionDates = new HashMap<>();
        for (HistoricalPositionEvent event : events) {
            firstPositionDates.merge(event.instrumentId(), event.effectiveDate(),
                    (left, right) -> left.isBefore(right) ? left : right);
        }
        Map<UUID, List<LocalDate>> priceDates = new HashMap<>();
        for (HistoricalPriceObservation price : prices) {
            priceDates.computeIfAbsent(price.instrumentId(), ignored -> new ArrayList<>())
                    .add(price.referenceDate());
        }
        priceDates.values().forEach(values -> values.sort(Comparator.naturalOrder()));

        List<InstrumentCoverage> coverage = new ArrayList<>();
        int candidateDays = 0;
        int carriedForwardCandidates = 0;
        int noPriorPriceCandidates = 0;
        for (Map.Entry<UUID, LocalDate> entry : firstPositionDates.entrySet()) {
            UUID instrumentId = entry.getKey();
            List<LocalDate> dates = priceDates.getOrDefault(instrumentId, List.of());
            Set<LocalDate> exactDates = new HashSet<>(dates);
            List<LocalDate> unverified = new ArrayList<>();
            int carried = 0;
            int noPrior = 0;
            LocalDate date = entry.getValue();
            while (!date.isAfter(endDate)) {
                if (isWeekday(date) && !exactDates.contains(date)) {
                    candidateDays++;
                    boolean hasPrior = hasPriorPrice(dates, date);
                    if (hasPrior) carried++; else noPrior++;
                    if (unverified.size() < MAX_DATES_PER_INSTRUMENT) unverified.add(date);
                }
                date = date.plusDays(1);
            }
            carriedForwardCandidates += carried;
            noPriorPriceCandidates += noPrior;
            coverage.add(new InstrumentCoverage(instrumentId, entry.getValue(), dates.size(),
                    carried, noPrior, unverified));
        }
        coverage.sort(Comparator.comparing(value -> value.instrumentId().toString()));
        return new PreflightResult(portfolioId, endDate, events.size(), prices.size(),
                firstPositionDates.size(), candidateDays, carriedForwardCandidates,
                noPriorPriceCandidates, false, coverage);
    }

    private boolean hasPriorPrice(List<LocalDate> dates, LocalDate date) {
        for (LocalDate priceDate : dates) {
            if (!priceDate.isAfter(date)) return true;
            break;
        }
        return false;
    }

    private boolean isWeekday(LocalDate date) {
        return date.getDayOfWeek() != DayOfWeek.SATURDAY
                && date.getDayOfWeek() != DayOfWeek.SUNDAY;
    }

    public record InstrumentCoverage(
            UUID instrumentId,
            LocalDate firstPositionDate,
            int priceObservationCount,
            int carriedForwardCandidateDays,
            int noPriorPriceCandidateDays,
            List<LocalDate> unverifiedWeekdays) {
    }

    public record PreflightResult(
            UUID portfolioId,
            LocalDate endDate,
            int sourceEventCount,
            int priceObservationCount,
            int instrumentCount,
            int unverifiedWeekdayCount,
            int carriedForwardCandidateDays,
            int noPriorPriceCandidateDays,
            boolean exchangeHolidayCalendarVerified,
            List<InstrumentCoverage> instruments) {
    }
}
