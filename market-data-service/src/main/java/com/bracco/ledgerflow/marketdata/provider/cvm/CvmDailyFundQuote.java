package com.bracco.ledgerflow.marketdata.provider.cvm;

import java.math.BigDecimal;
import java.time.LocalDate;

public record CvmDailyFundQuote(
        String cnpj,
        String subclassId,
        LocalDate referenceDate,
        BigDecimal nav,
        BigDecimal netAssets,
        boolean classLevel) {
    public String externalIdentifier() {
        return cnpj + (subclassId == null || subclassId.isBlank() ? "" : ":" + subclassId);
    }
}
