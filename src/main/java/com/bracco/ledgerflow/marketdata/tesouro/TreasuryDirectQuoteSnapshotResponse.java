package com.bracco.ledgerflow.marketdata.tesouro;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

public record TreasuryDirectQuoteSnapshotResponse(
        String officialTitle,
        LocalDate referenceDate,
        BigDecimal purchaseRate,
        BigDecimal redemptionRate,
        BigDecimal purchasePrice,
        BigDecimal redemptionPrice,
        BigDecimal markToMarketPrice,
        String source,
        Instant importedAt) {
}
