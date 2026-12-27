package com.bracco.ledgerflow.instrument;

import java.util.UUID;

public class InstrumentPriceNotEditableException extends RuntimeException {
    public InstrumentPriceNotEditableException(UUID priceId) {
        super("Only an active market price can be corrected: " + priceId);
    }
}
