package com.bracco.ledgerflow.common;

import java.math.BigDecimal;
import java.time.Instant;

public record ShortSellingConfirmationRequiredResponse(
        Instant timestamp,
        int status,
        String message,
        BigDecimal availableQuantity,
        BigDecimal requestedQuantity,
        BigDecimal shortQuantity,
        String path
) {
}
