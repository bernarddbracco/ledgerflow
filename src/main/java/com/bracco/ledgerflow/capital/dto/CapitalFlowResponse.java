package com.bracco.ledgerflow.capital.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

public record CapitalFlowResponse(
        UUID id,
        String flowType,
        LocalDate effectiveDate,
        String currency,
        BigDecimal amount,
        String description,
        String reason,
        String actor,
        Instant createdAt
) { }
