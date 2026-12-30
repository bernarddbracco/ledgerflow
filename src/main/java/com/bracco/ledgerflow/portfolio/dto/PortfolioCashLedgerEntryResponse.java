package com.bracco.ledgerflow.portfolio.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

public record PortfolioCashLedgerEntryResponse(
        UUID id,
        String entryType,
        LocalDate effectiveDate,
        String currency,
        BigDecimal signedAmount,
        String description,
        UUID instrumentId,
        UUID sourceAccountId,
        UUID destinationAccountId,
        UUID sourceTransactionId,
        UUID reversesEntryId,
        UUID correctionGroupId,
        String actor,
        String reason,
        Instant createdAt
) {
}
