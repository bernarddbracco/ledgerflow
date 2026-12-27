package com.bracco.ledgerflow.investment;

import java.math.BigDecimal;

public record LotAccountingResult(
        BigDecimal longCostRemoved,
        BigDecimal shortProceeds
) {
    public LotAccountingResult {
        if (longCostRemoved == null || shortProceeds == null
                || longCostRemoved.signum() < 0 || shortProceeds.signum() < 0) {
            throw new IllegalArgumentException("Lot accounting values cannot be negative");
        }
    }

    public static LotAccountingResult none() {
        return new LotAccountingResult(BigDecimal.ZERO.setScale(8), BigDecimal.ZERO.setScale(8));
    }
}
