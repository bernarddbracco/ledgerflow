package com.bracco.ledgerflow.portfolio.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

public record PortfolioCashSnapshotResponse(
        LocalDate referenceDate,
        String currency,
        BigDecimal openingBalance,
        BigDecimal inflows,
        BigDecimal outflows,
        BigDecimal closingBalance,
        int calculationVersion,
        Instant calculatedAt
) {
}
