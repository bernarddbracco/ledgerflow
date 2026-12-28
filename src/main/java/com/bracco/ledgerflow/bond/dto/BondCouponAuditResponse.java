package com.bracco.ledgerflow.bond.dto;

import java.time.Instant;
import java.util.UUID;

public record BondCouponAuditResponse(
        UUID id,
        UUID couponId,
        UUID changedByUserId,
        String previousValues,
        String newValues,
        Instant changedAt
) {
}
