package com.bracco.ledgerflow.instrument;

import java.util.UUID;

public class InstrumentPriceNotFoundException extends RuntimeException {

    public InstrumentPriceNotFoundException(UUID instrumentId) {
        super("No price snapshot found for instrument: " + instrumentId);
    }
}
