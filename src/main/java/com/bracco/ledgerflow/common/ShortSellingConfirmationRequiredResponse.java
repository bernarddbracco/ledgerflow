package com.bracco.ledgerflow.common;

import java.time.Instant;

public record ShortSellingConfirmationRequiredResponse(
        Instant timestamp,
        int status,
        String message,
        String availableQuantity,
        String requestedQuantity,
        String shortQuantity,
        String path
) {
}
