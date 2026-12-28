package com.bracco.ledgerflow.marketdata.provider.b3;

import java.math.BigDecimal;
import java.time.LocalDate;

public record B3CotahistQuote(
        LocalDate referenceDate,
        String ticker,
        String bdiCode,
        String marketType,
        String issuerName,
        String specification,
        String currency,
        BigDecimal closingPrice,
        String isin) {
}
