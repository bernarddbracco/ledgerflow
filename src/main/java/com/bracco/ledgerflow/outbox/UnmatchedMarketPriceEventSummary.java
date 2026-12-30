package com.bracco.ledgerflow.outbox;

import java.time.Instant;
import java.util.UUID;

public record UnmatchedMarketPriceEventSummary(
        UUID eventId,
        String providerCode,
        String providerIdentifier,
        String canonicalKey,
        String reasonCode,
        String status,
        int deliveryCount,
        Instant firstSeenAt,
        Instant lastSeenAt) {
}
