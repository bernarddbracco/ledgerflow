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
        assertEquals(BigDecimal.ZERO, BrazilianInvestmentTaxRates.iofRate(30));
        assertEquals(BigDecimal.ZERO, BrazilianInvestmentTaxRates.iofRate(45));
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
