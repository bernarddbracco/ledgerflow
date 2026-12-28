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
        BigDecimal total = schedule.stream().map(BondCouponInput::amortizationPercent)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        assertEquals(new BigDecimal("100.000000"), total);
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
    void doesNotInventPeriodicDatesWhenBothStartDatesAreUnknown() {
        List<BondCouponInput> schedule = BondPaymentScheduleGenerator.generate(
                null, null, LocalDate.of(2030, 5, 15), 2, "BULLET", "ISSUE_VALUE");

        assertTrue(schedule.isEmpty());
    }
}
