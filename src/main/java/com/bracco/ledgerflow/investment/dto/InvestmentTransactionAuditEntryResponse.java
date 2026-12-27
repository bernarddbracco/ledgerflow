package com.bracco.ledgerflow.investment.dto;

import java.time.Instant;
import java.util.UUID;

public record InvestmentTransactionAuditEntryResponse(
        UUID id,
        UUID investmentTransactionId,
        int revision,
        String action,
        String actor,
        String reason,
        Instant occurredAt,
        String beforeValues,
        String afterValues
) {
}
