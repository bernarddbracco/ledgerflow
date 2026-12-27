package com.bracco.ledgerflow.investment;

import java.math.BigDecimal;

public class ShortSellingConfirmationRequiredException extends RuntimeException {
    private final BigDecimal availableQuantity;
    private final BigDecimal requestedQuantity;
    private final BigDecimal shortQuantity;

    public ShortSellingConfirmationRequiredException(
            BigDecimal availableQuantity, BigDecimal requestedQuantity, BigDecimal shortQuantity) {
        super("The sale exceeds the current long position. Confirm to open or increase a short position.");
        this.availableQuantity = availableQuantity;
        this.requestedQuantity = requestedQuantity;
        this.shortQuantity = shortQuantity;
    }

    public BigDecimal getAvailableQuantity() { return availableQuantity; }
    public BigDecimal getRequestedQuantity() { return requestedQuantity; }
    public BigDecimal getShortQuantity() { return shortQuantity; }
}
