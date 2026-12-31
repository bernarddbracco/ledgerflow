package com.bracco.ledgerflow.investment;

import java.math.BigDecimal;
import java.math.RoundingMode;

/** Statutory daily IOF and regressive income-tax rates for standard Brazilian fixed-income taxation. */
public final class BrazilianInvestmentTaxRates {
    private static final int[] IOF_PERCENT = {
        96, 93, 90, 86, 83, 80, 76, 73, 70, 66,
        63, 60, 56, 53, 50, 46, 43, 40, 36, 33,
        30, 26, 23, 20, 16, 13, 10, 6, 3, 0
    };

    private BrazilianInvestmentTaxRates() {}

    /** Returns zero from day 30 onward. Same-day redemptions use the day-one rate. */
    public static BigDecimal iofRate(long holdingDays) {
        if (holdingDays >= 30) return BigDecimal.ZERO;
        int day = (int) Math.max(1, holdingDays);
        return BigDecimal.valueOf(IOF_PERCENT[day - 1])
                .divide(BigDecimal.valueOf(100), 6, RoundingMode.HALF_UP);
    }

    public static BigDecimal fixedIncomeIncomeTaxRate(long holdingDays) {
        if (holdingDays <= 180) return new BigDecimal("0.225");
        if (holdingDays <= 360) return new BigDecimal("0.20");
        if (holdingDays <= 720) return new BigDecimal("0.175");
        return new BigDecimal("0.15");
    }

    public static BigDecimal calculateIof(BigDecimal taxableGain, long holdingDays) {
        if (taxableGain == null || taxableGain.signum() <= 0) return BigDecimal.ZERO.setScale(8);
        return taxableGain.multiply(iofRate(holdingDays)).setScale(8, RoundingMode.HALF_UP)
                .min(taxableGain);
    }

    public static BigDecimal calculateIncomeTax(BigDecimal taxableGain, BigDecimal iof, long holdingDays) {
        BigDecimal base = taxableGain.subtract(iof).max(BigDecimal.ZERO);
        return base.multiply(fixedIncomeIncomeTaxRate(holdingDays)).setScale(8, RoundingMode.HALF_UP);
    }
}
