package com.bracco.ledgerflow.bond;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.bracco.ledgerflow.bond.dto.BondCouponInput;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;

class BondPaymentScheduleGeneratorTest {

    @Test
    void generatesSemiannualBulletPaymentsThroughMaturity() {
        List<BondCouponInput> schedule = BondPaymentScheduleGenerator.generate(
                LocalDate.of(2024, 1, 15), LocalDate.of(2024, 1, 15),
                LocalDate.of(2025, 1, 15), 2, "BULLET", "ISSUE_VALUE");

        assertEquals(2, schedule.size());
        assertEquals(LocalDate.of(2024, 7, 15), schedule.get(0).paymentDate());
        assertEquals(LocalDate.of(2025, 1, 15), schedule.get(1).paymentDate());
        assertEquals(new BigDecimal("0.000000"), schedule.get(0).amortizationPercent());
        assertEquals(null, schedule.get(1).amortizationPercent());
    }

    @Test
    void generatesSingleMaturityRedemptionForNoCouponBond() {
        List<BondCouponInput> schedule = BondPaymentScheduleGenerator.generate(
                null, null, LocalDate.of(2030, 5, 15), 0, "BULLET", "ISSUE_VALUE");

        assertEquals(1, schedule.size());
        assertEquals(LocalDate.of(2030, 5, 15), schedule.getFirst().paymentDate());
        assertEquals(null, schedule.getFirst().amortizationPercent());
    }

    @Test
    void distributesSacPrincipalAcrossAllPaymentDates() {
        List<BondCouponInput> schedule = BondPaymentScheduleGenerator.generate(
                null, LocalDate.of(2024, 1, 1), LocalDate.of(2025, 1, 1), 4, "SAC", "ISSUE_VALUE");

        assertEquals(4, schedule.size());
        assertEquals(new BigDecimal("25.000000"), schedule.get(0).amortizationPercent());
        assertEquals(new BigDecimal("25.000000"), schedule.get(1).amortizationPercent());
        assertEquals(new BigDecimal("25.000000"), schedule.get(2).amortizationPercent());
        assertEquals(null, schedule.getLast().amortizationPercent());
    }

    @Test
    void setsMaturityToFullOutstandingPrincipalForCouponDateBasis() {
        List<BondCouponInput> schedule = BondPaymentScheduleGenerator.generate(
                null, LocalDate.of(2024, 1, 1), LocalDate.of(2025, 1, 1), 2,
                "PERIODIC_INTEREST", "COUPON_DATE_VALUE");
        assertEquals(new BigDecimal("100.000000"), schedule.getLast().amortizationPercent());
    }

    @Test
    void generatesSacPercentagesAgainstDecliningOutstandingPrincipal() {
        List<BondCouponInput> schedule = BondPaymentScheduleGenerator.generate(
                null, LocalDate.of(2024, 1, 1), LocalDate.of(2025, 1, 1), 4,
                "SAC", "COUPON_DATE_VALUE");
        assertEquals(new BigDecimal("25.000000"), schedule.get(0).amortizationPercent());
        assertEquals(new BigDecimal("33.333333"), schedule.get(1).amortizationPercent());
        assertEquals(new BigDecimal("50.000000"), schedule.get(2).amortizationPercent());
        assertEquals(new BigDecimal("100.000000"), schedule.get(3).amortizationPercent());
    }

    @Test
    void fillsMaturityAmortizationWithRemainingIssueFaceValue() {
        List<BondCouponInput> draft = List.of(
                new BondCouponInput(LocalDate.of(2024, 6, 30), new BigDecimal("20"), false),
                new BondCouponInput(LocalDate.of(2024, 12, 31), new BigDecimal("30"), false),
                new BondCouponInput(LocalDate.of(2025, 6, 30), null, false));
        List<BondCouponInput> normalized = BondService.normalizeSchedule(
                draft, LocalDate.of(2025, 6, 30), "ISSUE_VALUE");
        assertEquals(new BigDecimal("50.000000"), normalized.getLast().amortizationPercent());
    }

    @Test
    void forcesMaturityToOneHundredPercentOfOutstandingPrincipal() {
        List<BondCouponInput> draft = List.of(
                new BondCouponInput(LocalDate.of(2024, 6, 30), new BigDecimal("25"), false),
                new BondCouponInput(LocalDate.of(2024, 12, 31), null, false));
        List<BondCouponInput> normalized = BondService.normalizeSchedule(
                draft, LocalDate.of(2024, 12, 31), "COUPON_DATE_VALUE");
        assertEquals(new BigDecimal("100.000000"), normalized.getLast().amortizationPercent());
        assertEquals(BigDecimal.ZERO.setScale(6), normalized.getLast().amortizationPercent().subtract(new BigDecimal("100.000000")));
    }

    @Test
    void rejectsIssueValueAmortizationAboveOneHundredPercent() {
        List<BondCouponInput> draft = List.of(
                new BondCouponInput(LocalDate.of(2024, 6, 30), new BigDecimal("80"), false),
                new BondCouponInput(LocalDate.of(2024, 12, 31), new BigDecimal("30"), false));
        org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException.class,
                () -> BondService.normalizeSchedule(draft, LocalDate.of(2024, 12, 31), "ISSUE_VALUE"));
    }

    @Test
    void doesNotInventPeriodicDatesWhenBothStartDatesAreUnknown() {
        List<BondCouponInput> schedule = BondPaymentScheduleGenerator.generate(
                null, null, LocalDate.of(2030, 5, 15), 2, "BULLET", "ISSUE_VALUE");

        assertTrue(schedule.isEmpty());
    }

    @Test
    void anchorsCouponDatesToIssueDateWhenAccrualStartsLater() {
        List<BondCouponInput> schedule = BondPaymentScheduleGenerator.generate(
                LocalDate.of(2026, 3, 15), LocalDate.of(2026, 4, 1),
                LocalDate.of(2027, 3, 15), 4, "PERIODIC_INTEREST", "ISSUE_VALUE");
        assertEquals(List.of(LocalDate.of(2026, 6, 15), LocalDate.of(2026, 9, 15),
                LocalDate.of(2026, 12, 15), LocalDate.of(2027, 3, 15)),
                schedule.stream().map(BondCouponInput::paymentDate).toList());
    }

    @Test
    void preservesEndOfMonthCouponDatesAcrossShortMonths() {
        List<BondCouponInput> schedule = BondPaymentScheduleGenerator.generate(
                LocalDate.of(2026, 1, 31), LocalDate.of(2026, 1, 31),
                LocalDate.of(2026, 7, 31), 12, "PERIODIC_INTEREST", "ISSUE_VALUE");
        assertEquals(List.of(LocalDate.of(2026, 2, 28), LocalDate.of(2026, 3, 31),
                LocalDate.of(2026, 4, 30), LocalDate.of(2026, 5, 31),
                LocalDate.of(2026, 6, 30), LocalDate.of(2026, 7, 31)),
                schedule.stream().map(BondCouponInput::paymentDate).toList());
    }

}
