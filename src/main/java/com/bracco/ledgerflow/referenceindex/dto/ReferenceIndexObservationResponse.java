package com.bracco.ledgerflow.referenceindex.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

public record ReferenceIndexObservationResponse(
        UUID id,
        UUID indexId,
        LocalDate referenceDate,
        LocalDate publicationDate,
        BigDecimal value,
        BigDecimal dailyVariation,
        Integer periodBusinessDays,
        String source,
        Instant createdAt,
        String origin,
        Instant updatedAt
) {
}
