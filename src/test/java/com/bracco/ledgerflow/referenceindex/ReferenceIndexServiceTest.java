package com.bracco.ledgerflow.referenceindex;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import org.junit.jupiter.api.Test;

class ReferenceIndexServiceTest {

    @Test
    void shouldDeriveEquivalentDailyRateFromMonthlyRate() {
        BigDecimal daily = ReferenceIndexService.calculateDailyEquivalent(
                new BigDecimal("0.03"), 21);

        BigDecimal recomposed = BigDecimal.ONE.add(daily).pow(21);
        assertTrue(recomposed.subtract(new BigDecimal("1.03")).abs()
                .compareTo(new BigDecimal("0.00000000000001")) < 0);
    }

    @Test
    void shouldConvertAnAnnualizedRateUsing252BusinessDays() {
        BigDecimal daily = ReferenceIndexService.calculateDailyEquivalent(
                new BigDecimal("0.1315"), 252);

        BigDecimal recomposed = BigDecimal.ONE.add(daily).pow(252);
        assertTrue(recomposed.subtract(new BigDecimal("1.1315")).abs()
                .compareTo(new BigDecimal("0.00000000000001")) < 0);
    }

    @Test
    void shouldReturnTheSameRateForAOneBusinessDayPeriod() {
        BigDecimal daily = ReferenceIndexService.calculateDailyEquivalent(
                new BigDecimal("0.00045678"), 1);
        assertEquals(0, daily.compareTo(new BigDecimal("0.00045678")));
    }

    @Test
    void shouldRejectInvalidMonthlyPeriodLength() {
        assertThrows(IllegalArgumentException.class, () ->
                ReferenceIndexService.calculateDailyEquivalent(new BigDecimal("0.03"), 0));
        assertThrows(IllegalArgumentException.class, () ->
                ReferenceIndexService.calculateDailyEquivalent(new BigDecimal("-1.0"), 21));
    }
}
