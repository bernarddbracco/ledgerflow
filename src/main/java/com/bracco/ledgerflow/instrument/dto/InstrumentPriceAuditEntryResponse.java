package com.bracco.ledgerflow.instrument.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record InstrumentPriceAuditEntryResponse(
        UUID id,
        UUID instrumentPriceId,
        String action,
        String actor,
        String reason,
        Instant occurredAt,
        BigDecimal previousPrice,
        BigDecimal newPrice,
        Instant previousEffectiveAt,
        Instant newEffectiveAt,
        UUID relatedPriceId
) {
}
