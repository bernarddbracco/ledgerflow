package com.bracco.ledgerflow.marketdata.cvm;

import java.math.BigDecimal;
import java.time.LocalDate;

public record CvmFundDailyQuote(
        String instrumentCode,
        LocalDate referenceDate,
        BigDecimal nav
) {
}
