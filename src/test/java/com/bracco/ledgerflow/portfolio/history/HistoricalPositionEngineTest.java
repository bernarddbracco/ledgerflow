package com.bracco.ledgerflow.portfolio.history;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.bracco.ledgerflow.portfolio.PortfolioSnapshotQualityStatus;
import com.bracco.ledgerflow.portfolio.ValuationPriceSelection;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class HistoricalPositionEngineTest {
    private static final UUID INSTRUMENT = UUID.fromString("00000000-0000-0000-0000-000000000100");
    private static final String BRL = "BRL";
    private final HistoricalPositionEngine engine = new HistoricalPositionEngine();

    @Test
    void replaysMovementsChronologicallyAndCarriesPositionAcrossDays() {
        LocalDate firstDay = LocalDate.of(2026, 1, 2);
        HistoricalPositionMovement sale = movement("00000000-0000-0000-0000-000000000002",
                firstDay.plusDays(1), 10, "-3", "-30", "0", "45", "0", "0", "0", "15");
        HistoricalPositionMovement purchase = movement("00000000-0000-0000-0000-000000000001",
                firstDay, 10, "10", "100", "100", "0", "0", "0", "0", "0");

        List<DailyPositionSnapshot> snapshots = collect(
                List.of(sale, purchase), List.of(price(firstDay, "12.00")),
                firstDay, firstDay.plusDays(2));

        assertThat(snapshots).hasSize(3);
        assertThat(snapshots.get(0).quantity()).isEqualByComparingTo("10");
        assertThat(snapshots.get(0).costBasis()).isEqualByComparingTo("100");
        assertThat(snapshots.get(1).quantity()).isEqualByComparingTo("7");
        assertThat(snapshots.get(1).costBasis()).isEqualByComparingTo("70");
        assertThat(snapshots.get(1).saleAmount()).isEqualByComparingTo("45");
        assertThat(snapshots.get(1).realizedPnl()).isEqualByComparingTo("15");
        assertThat(snapshots.get(2).quantity()).isEqualByComparingTo("7");
        assertThat(snapshots.get(2).saleAmount()).isEqualByComparingTo("0");
        assertThat(snapshots.get(2).qualityStatus()).isEqualTo(PortfolioSnapshotQualityStatus.COMPLETE);
    }

    @Test
    void snapshotsCarryDeterministicCumulativeSourceEventFingerprint() {
        LocalDate day = LocalDate.of(2026, 1, 5);
        HistoricalPositionMovement original = movement("00000000-0000-0000-0000-000000000005",
                day, 10, "2", "20", "20", "0", "0", "0", "0", "0");
        HistoricalPositionMovement revisedSource = movement("00000000-0000-0000-0000-000000000006",
                day, 10, "2", "20", "20", "0", "0", "0", "0", "0");

        DailyPositionSnapshot first = collect(List.of(original), List.of(price(day, "10")), day, day).getFirst();
        DailyPositionSnapshot second = collect(List.of(revisedSource), List.of(price(day, "10")), day, day).getFirst();

        assertThat(first.sourceEventCount()).isEqualTo(1);
        assertThat(first.lastSourceEventId()).isEqualTo(original.id());
        assertThat(first.sourceEventFingerprint()).hasSize(64);
        assertThat(second.sourceEventFingerprint()).isNotEqualTo(first.sourceEventFingerprint());
    }

    @Test
    void separatesInterestFromReturnedPrincipalAndDoesNotChangeUnitsForFundAmortization() {
        LocalDate day = LocalDate.of(2026, 2, 10);
        HistoricalPositionMovement purchase = movement("00000000-0000-0000-0000-000000000011",
                day.minusDays(1), 10, "100", "1000", "1000", "0", "0", "0", "0", "0");
        HistoricalPositionMovement fundPayment = movement("00000000-0000-0000-0000-000000000012",
                day, 20, "0", "-100", "0", "0", "25", "75", "0", "0");

        DailyPositionSnapshot snapshot = collect(List.of(purchase, fundPayment),
                List.of(price(day, "11.00")), day, day).get(0);

        assertThat(snapshot.quantity()).isEqualByComparingTo("100");
        assertThat(snapshot.costBasis()).isEqualByComparingTo("900");
        assertThat(snapshot.interestIncomeReceived()).isEqualByComparingTo("25");
        assertThat(snapshot.principalReturned()).isEqualByComparingTo("75");
        assertThat(snapshot.cashDistributionsReceivedAmount()).isEqualByComparingTo("100");
        assertThat(snapshot.marketValue()).isEqualByComparingTo("1100");
        assertThat(snapshot.unrealizedPnl()).isEqualByComparingTo("200");
    }

    @Test
    void doesNotInventMarketValueWhenPriceIsMissingOrInAnotherCurrency() {
        LocalDate day = LocalDate.of(2026, 3, 3);
        HistoricalPositionMovement purchase = movement("00000000-0000-0000-0000-000000000021",
                day, 10, "2", "200", "200", "0", "0", "0", "0", "0");
        HistoricalPriceObservation wrongCurrency = new HistoricalPriceObservation(
                UUID.fromString("00000000-0000-0000-0000-000000000099"), INSTRUMENT,
                day, new BigDecimal("40"), "USD", "provider", Instant.parse("2026-03-03T20:00:00Z"));

        DailyPositionSnapshot snapshot = collect(List.of(purchase), List.of(wrongCurrency), day, day).get(0);

        assertThat(snapshot.closingPrice()).isNull();
        assertThat(snapshot.marketValue()).isNull();
        assertThat(snapshot.unrealizedPnl()).isNull();
        assertThat(snapshot.qualityStatus()).isEqualTo(PortfolioSnapshotQualityStatus.PARTIAL);
    }

    @Test
    void usesLatestPriceNotAfterReferenceDateAndKeepsPriceProvenance() {
        LocalDate day = LocalDate.of(2026, 4, 6);
        HistoricalPositionMovement purchase = movement("00000000-0000-0000-0000-000000000031",
                day.minusDays(3), 10, "2", "200", "200", "0", "0", "0", "0", "0");
        HistoricalPriceObservation older = price(day.minusDays(4), "90");
        HistoricalPriceObservation future = price(day.plusDays(1), "120");

        DailyPositionSnapshot snapshot = collect(List.of(purchase), List.of(future, older),
                day, day).get(0);

        assertThat(snapshot.closingPrice()).isEqualByComparingTo("90");
        assertThat(snapshot.priceReferenceDate()).isEqualTo(day.minusDays(4));
        assertThat(snapshot.priceObservationId()).isEqualTo(older.id());
        assertThat(snapshot.qualityStatus()).isEqualTo(PortfolioSnapshotQualityStatus.CARRIED_FORWARD);
    }

    @Test
    void calculatesShortPositionUnrealizedPnlUsingShortProceedsConvention() {
        LocalDate day = LocalDate.of(2026, 4, 20);
        HistoricalPositionMovement shortSale = movement("00000000-0000-0000-0000-000000000035",
                day, 10, "-5", "500", "0", "500", "0", "0", "0", "0");

        DailyPositionSnapshot snapshot = collect(List.of(shortSale),
                List.of(price(day, "80")), day, day).get(0);

        assertThat(snapshot.quantity()).isEqualByComparingTo("-5");
        assertThat(snapshot.costBasis()).isEqualByComparingTo("500");
        assertThat(snapshot.marketValue()).isEqualByComparingTo("-400");
        assertThat(snapshot.unrealizedPnl()).isEqualByComparingTo("100");
    }

    @Test
    void appliesLongTradesUsingPersistedLotCostAllocations() {
        LocalDate buyDate = LocalDate.of(2026, 6, 1);
        HistoricalInvestmentTransaction buy = trade(
                "00000000-0000-0000-0000-000000000051", buyDate,
                HistoricalInvestmentTransaction.Side.BUY, "10", "100", "0", "0");
        HistoricalInvestmentTransaction sell = trade(
                "00000000-0000-0000-0000-000000000052", buyDate.plusDays(1),
                HistoricalInvestmentTransaction.Side.SELL, "4", "60", "40", "0");

        List<DailyPositionSnapshot> snapshots = collect(List.of(sell, buy), List.of(),
                buyDate, buyDate.plusDays(1));

        assertThat(snapshots).hasSize(2);
        assertThat(snapshots.get(1).quantity()).isEqualByComparingTo("6");
        assertThat(snapshots.get(1).costBasis()).isEqualByComparingTo("60");
        assertThat(snapshots.get(1).realizedPnl()).isEqualByComparingTo("20");
        assertThat(snapshots.get(0).purchaseAmount()).isEqualByComparingTo("100");
        assertThat(snapshots.get(1).saleAmount()).isEqualByComparingTo("60");
    }

    @Test
    void appliesShortOpeningPartialCoverAndLongFlipFromImmutableLotAllocations() {
        LocalDate day = LocalDate.of(2026, 6, 10);
        HistoricalInvestmentTransaction shortSale = trade(
                "00000000-0000-0000-0000-000000000061", day,
                HistoricalInvestmentTransaction.Side.SELL, "5", "500", "0", "500");
        HistoricalInvestmentTransaction partialCover = trade(
                "00000000-0000-0000-0000-000000000062", day.plusDays(1),
                HistoricalInvestmentTransaction.Side.BUY, "2", "180", "0", "200");
        HistoricalInvestmentTransaction coverAndFlip = trade(
                "00000000-0000-0000-0000-000000000063", day.plusDays(2),
                HistoricalInvestmentTransaction.Side.BUY, "4", "360", "0", "300");

        List<DailyPositionSnapshot> snapshots = collect(
                List.of(coverAndFlip, shortSale, partialCover), List.of(),
                day, day.plusDays(2));

        DailyPositionSnapshot partial = snapshots.get(1);
        DailyPositionSnapshot flipped = snapshots.get(2);
        assertThat(partial.quantity()).isEqualByComparingTo("-3");
        assertThat(partial.costBasis()).isEqualByComparingTo("300");
        assertThat(partial.realizedPnl()).isEqualByComparingTo("20");
        assertThat(flipped.quantity()).isEqualByComparingTo("1");
        assertThat(flipped.costBasis()).isEqualByComparingTo("90");
        assertThat(flipped.realizedPnl()).isEqualByComparingTo("50");
    }

    @Test
    void rejectsClosingLongPositionWhenPersistedLotAllocationsDoNotRemoveAllCostBasis() {
        LocalDate day = LocalDate.of(2026, 7, 1);
        HistoricalInvestmentTransaction buy = trade(
                "00000000-0000-0000-0000-000000000071", day,
                HistoricalInvestmentTransaction.Side.BUY, "10", "100", "0", "0");
        HistoricalInvestmentTransaction incompleteSell = trade(
                "00000000-0000-0000-0000-000000000072", day.plusDays(1),
                HistoricalInvestmentTransaction.Side.SELL, "10", "120", "90", "0");

        assertThatThrownBy(() -> collect(List.of(buy, incompleteSell), List.of(),
                day, day.plusDays(1)))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("complete long cost basis");
    }

    @Test
    void appliesExistingPersonalVersusOfficialPricePreferenceAndKeepsExactProvenance() {
        LocalDate day = LocalDate.of(2026, 8, 1);
        HistoricalPositionMovement opening = movement("00000000-0000-0000-0000-000000000081",
                day, 10, "1", "50", "50", "0", "0", "0", "0", "0");
        Instant officialRecordedAt = Instant.parse("2026-08-02T18:00:00Z");
        Instant personalRecordedAt = Instant.parse("2026-08-01T18:00:00Z");
        HistoricalPriceObservation personal = new HistoricalPriceObservation(
                UUID.fromString("00000000-0000-0000-0000-000000000082"),
                INSTRUMENT, day, new BigDecimal("90"), BRL, "PERSONAL/MANUAL",
                HistoricalPriceObservation.SourceType.PERSONAL,
                day.atStartOfDay(ZoneId.of("America/Sao_Paulo")).toInstant(), personalRecordedAt);
        HistoricalPriceObservation official = new HistoricalPriceObservation(
                UUID.fromString("00000000-0000-0000-0000-000000000083"),
                INSTRUMENT, day.plusDays(1), new BigDecimal("110"), BRL, "OFFICIAL_PROVIDER/provider/CLOSE",
                HistoricalPriceObservation.SourceType.OFFICIAL,
                day.plusDays(1).atTime(18, 0).atZone(ZoneId.of("America/Sao_Paulo")).toInstant(),
                officialRecordedAt);

        List<DailyPositionSnapshot> preferred = new ArrayList<>();
        engine.reconstruct(List.of(opening), List.of(official, personal), day.plusDays(1), day.plusDays(1),
                ValuationPriceSelection.Policy.PREFER_PERSONAL, preferred::add);
        List<DailyPositionSnapshot> officialOnly = new ArrayList<>();
        engine.reconstruct(List.of(opening), List.of(official, personal), day.plusDays(1), day.plusDays(1),
                ValuationPriceSelection.Policy.OFFICIAL_ONLY, officialOnly::add);

        assertThat(preferred.getFirst().closingPrice()).isEqualByComparingTo("90");
        assertThat(preferred.getFirst().priceSource()).isEqualTo("PERSONAL/MANUAL");
        assertThat(preferred.getFirst().priceRecordedAt()).isEqualTo(personalRecordedAt);
        assertThat(officialOnly.getFirst().closingPrice()).isEqualByComparingTo("110");
        assertThat(officialOnly.getFirst().priceEffectiveAt()).isEqualTo(official.effectiveAt());
    }

    @Test
    void rejectsDuplicateMovementIdsAndInvalidDateRange() {
        LocalDate day = LocalDate.of(2026, 5, 1);
        HistoricalPositionMovement event = movement("00000000-0000-0000-0000-000000000041",
                day, 10, "1", "10", "10", "0", "0", "0", "0", "0");

        assertThatThrownBy(() -> collect(List.of(event, event), List.of(), day, day))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Duplicate");
        assertThatThrownBy(() -> collect(List.of(event), List.of(), day.plusDays(1), day))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("precede");
    }

    private List<DailyPositionSnapshot> collect(
            List<? extends HistoricalPositionEvent> movements,
            List<HistoricalPriceObservation> prices,
            LocalDate from,
            LocalDate to) {
        List<DailyPositionSnapshot> snapshots = new ArrayList<>();
        engine.reconstruct(movements, prices, from, to, snapshots::add);
        return snapshots;
    }

    private HistoricalPriceObservation price(LocalDate date, String value) {
        return new HistoricalPriceObservation(
                UUID.nameUUIDFromBytes(("price-" + date + "-" + value).getBytes()),
                INSTRUMENT, date, new BigDecimal(value), BRL, "test-provider",
                Instant.parse("2026-01-01T00:00:00Z").plusSeconds(date.toEpochDay()));
    }

    private HistoricalInvestmentTransaction trade(
            String id, LocalDate date, HistoricalInvestmentTransaction.Side side,
            String quantity, String netAmount, String longCostRemoved, String shortProceeds) {
        return new HistoricalInvestmentTransaction(UUID.fromString(id), INSTRUMENT, date,
                10, 1, BRL, side, new BigDecimal(quantity), new BigDecimal(netAmount),
                new BigDecimal(longCostRemoved), new BigDecimal(shortProceeds),
                Instant.parse("2026-01-01T00:00:00Z").plusSeconds(date.toEpochDay()));
    }

    private HistoricalPositionMovement movement(
            String id, LocalDate date, int priority, String quantityDelta, String costBasisDelta,
            String purchase, String sale, String interest, String principal, String other, String realizedPnl) {
        return new HistoricalPositionMovement(UUID.fromString(id), INSTRUMENT, date, priority, 1, BRL,
                HistoricalPositionMovement.MovementKind.OTHER,
                new BigDecimal(quantityDelta), new BigDecimal(costBasisDelta),
                new BigDecimal(purchase), new BigDecimal(sale), new BigDecimal(interest),
                new BigDecimal(principal), new BigDecimal(other), new BigDecimal(realizedPnl));
    }
}
