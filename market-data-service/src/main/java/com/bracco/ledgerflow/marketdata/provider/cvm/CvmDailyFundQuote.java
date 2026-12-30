package com.bracco.ledgerflow.marketdata.provider.cvm;

import java.math.BigDecimal;
import java.time.LocalDate;

public record CvmDailyFundQuote(
        String cnpj,
        String fundCnpj,
        String subclassId,
        LocalDate referenceDate,
        BigDecimal nav,
        BigDecimal netAssets,
        BigDecimal dailySubscriptions,
        BigDecimal dailyRedemptions,
        Long shareholderCount,
        boolean classLevel) {
    public String externalIdentifier() {
        return cnpj + (subclassId == null || subclassId.isBlank() ? "" : ":" + subclassId);
    }

    public String entityType() {
        if (subclassId != null && !subclassId.isBlank()) return "SUBCLASS";
        return classLevel ? "CLASS" : "FUND";
    }
}
