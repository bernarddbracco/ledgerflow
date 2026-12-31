package com.bracco.ledgerflow.transfer.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

public record PortfolioTransferResponse(
        UUID id,
        UUID sourcePortfolioId,
        UUID destinationPortfolioId,
        UUID sourceCashEntryId,
        UUID destinationCashEntryId,
        LocalDate effectiveDate,
        String currency,
        BigDecimal amount,
        boolean replayed,
        Instant createdAt
) { }
