package com.bracco.ledgerflow.referenceindex.dto;

import java.time.Instant;
import java.util.UUID;

public record ReferenceIndexResponse(
        UUID id,
        String code,
        String name,
        String periodicity,
        boolean referencePreviousMonth,
        boolean active,
        String source,
        Instant createdAt
) {
}
