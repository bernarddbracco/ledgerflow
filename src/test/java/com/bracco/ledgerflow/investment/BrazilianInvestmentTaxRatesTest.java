package com.bracco.ledgerflow.investment;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.math.BigDecimal;
import org.junit.jupiter.api.Test;

class BrazilianInvestmentTaxRatesTest {
    @Test
    void ioFollowsDailyRegressiveTableAndReachesZeroOnDayThirty() {
        assertEquals(new BigDecimal("0.960000"), BrazilianInvestmentTaxRates.iofRate(1));
        assertEquals(new BigDecimal("0.930000"), BrazilianInvestmentTaxRates.iofRate(2));
        assertEquals(new BigDecimal("0.030000"), BrazilianInvestmentTaxRates.iofRate(29));
        assertEquals(0, BigDecimal.ZERO.compareTo(BrazilianInvestmentTaxRates.iofRate(30)));
        assertEquals(BigDecimal.ZERO, BrazilianInvestmentTaxRates.iofRate(45));
    }

    @Test
    void allThirtyDailyIofRatesMatchTheRegressiveTable() {
        int[] expected = {96, 93, 90, 86, 83, 80, 76, 73, 70, 66,
                63, 60, 56, 53, 50, 46, 43, 40, 36, 33,
                30, 26, 23, 20, 16, 13, 10, 6, 3, 0};
        for (int day = 1; day <= 30; day++) {
            BigDecimal expectedRate = BigDecimal.valueOf(expected[day - 1])
                    .divide(BigDecimal.valueOf(100), 6, java.math.RoundingMode.HALF_UP);
            BigDecimal actualRate = BrazilianInvestmentTaxRates.iofRate(day);
            assertEquals(0, expectedRate.compareTo(actualRate), "day " + day);
        }
    }

    @Test
    void sameDayRedemptionUsesFirstDayIofRate() {
        assertEquals(new BigDecimal("0.960000"), BrazilianInvestmentTaxRates.iofRate(0));
    }

    @Test
    void fixedIncomeIncomeTaxUsesRegressiveBracketBoundaries() {
        assertEquals(new BigDecimal("0.225"), BrazilianInvestmentTaxRates.fixedIncomeIncomeTaxRate(180));
        assertEquals(new BigDecimal("0.20"), BrazilianInvestmentTaxRates.fixedIncomeIncomeTaxRate(181));
        assertEquals(new BigDecimal("0.20"), BrazilianInvestmentTaxRates.fixedIncomeIncomeTaxRate(360));
        assertEquals(new BigDecimal("0.175"), BrazilianInvestmentTaxRates.fixedIncomeIncomeTaxRate(361));
        assertEquals(new BigDecimal("0.175"), BrazilianInvestmentTaxRates.fixedIncomeIncomeTaxRate(720));
        assertEquals(new BigDecimal("0.15"), BrazilianInvestmentTaxRates.fixedIncomeIncomeTaxRate(721));
    }

    @Test
    void incomeTaxBaseIsReducedByIofBeforeApplyingIncomeTax() {
        BigDecimal gain = new BigDecimal("100.00");
        BigDecimal iof = BrazilianInvestmentTaxRates.calculateIof(gain, 1);
        assertEquals(new BigDecimal("96.00000000"), iof);
        assertEquals(new BigDecimal("0.90000000"),
                BrazilianInvestmentTaxRates.calculateIncomeTax(gain, iof, 1));
    }
}
