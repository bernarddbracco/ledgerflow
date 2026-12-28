package com.bracco.ledgerflow.marketdata.provider.tesouro;

import java.math.BigDecimal;
import java.time.LocalDate;

public record TreasuryDirectQuote(
        String title,
        LocalDate maturityDate,
        LocalDate referenceDate,
        BigDecimal purchaseYield,
        BigDecimal saleYield,
        BigDecimal purchasePrice,
        BigDecimal salePrice,
        BigDecimal markToMarketPrice) {
}
