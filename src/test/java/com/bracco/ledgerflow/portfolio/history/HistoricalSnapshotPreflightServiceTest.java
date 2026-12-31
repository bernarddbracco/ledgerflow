package com.bracco.ledgerflow.portfolio.history;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.bracco.ledgerflow.portfolio.Portfolio;
import com.bracco.ledgerflow.portfolio.PortfolioRepository;
import com.bracco.ledgerflow.portfolio.ValuationPriceSelection;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class HistoricalSnapshotPreflightServiceTest {
    @Test
    void skipsWeekendsAndReportsWeekdaysWithoutQuotesAsUnverifiedCandidates() {
        UUID ownerId = UUID.randomUUID();
        UUID portfolioId = UUID.randomUUID();
        UUID instrumentId = UUID.randomUUID();
        LocalDate friday = LocalDate.of(2026, 1, 2);
        LocalDate monday = LocalDate.of(2026, 1, 5);

        PortfolioRepository portfolios = mock(PortfolioRepository.class);
        HistoricalPositionSourceRepository eventSources = mock(HistoricalPositionSourceRepository.class);
        HistoricalPriceSourceRepository priceSources = mock(HistoricalPriceSourceRepository.class);
        when(portfolios.findByIdAndOwnerId(ownerId, portfolioId)).thenReturn(Optional.of(mock(Portfolio.class)));
        HistoricalPositionMovement opening = new HistoricalPositionMovement(
                UUID.randomUUID(), instrumentId, friday, 10, 1, "BRL",
                HistoricalPositionMovement.MovementKind.PURCHASE,
                new BigDecimal("1"), new BigDecimal("10"), new BigDecimal("10"),
                BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
                BigDecimal.ZERO, Instant.parse("2026-01-02T18:00:00Z"));
        when(eventSources.loadLegacyOpeningMovements(ownerId, portfolioId, monday)).thenReturn(List.of(opening));
        when(eventSources.loadConfirmedTransactions(ownerId, portfolioId, monday)).thenReturn(List.of());
        when(eventSources.loadFundIncomeMovements(ownerId, portfolioId, monday)).thenReturn(List.of());
        when(eventSources.loadBondPaymentMovements(ownerId, portfolioId, monday)).thenReturn(List.of());
        when(eventSources.loadListedAssetCorporateActionMovements(ownerId, portfolioId, monday)).thenReturn(List.of());
        HistoricalPriceObservation fridayPrice = new HistoricalPriceObservation(
                UUID.randomUUID(), instrumentId, friday, new BigDecimal("10"), "BRL", "B3",
                HistoricalPriceObservation.SourceType.OFFICIAL,
                friday.atStartOfDay(java.time.ZoneId.of("America/Sao_Paulo")).toInstant(),
                Instant.parse("2026-01-02T20:00:00Z"));
        when(priceSources.loadPriceObservations(ownerId, portfolioId, monday,
                ValuationPriceSelection.Policy.PREFER_PERSONAL)).thenReturn(List.of(fridayPrice));

        HistoricalSnapshotPreflightService service =
                new HistoricalSnapshotPreflightService(eventSources, priceSources, portfolios);
        var result = service.inspect(ownerId, portfolioId, monday);

        assertThat(result.unverifiedWeekdayCount()).isEqualTo(1);
        assertThat(result.carriedForwardCandidateDays()).isEqualTo(1);
        assertThat(result.noPriorPriceCandidateDays()).isZero();
        assertThat(result.exchangeHolidayCalendarVerified()).isFalse();
        assertThat(result.instruments()).singleElement().satisfies(coverage ->
                assertThat(coverage.unverifiedWeekdays()).containsExactly(monday));
    }
}
