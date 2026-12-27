package com.bracco.ledgerflow.instrument;

import java.util.UUID;

public class InstrumentNotFoundException extends RuntimeException {

    public InstrumentNotFoundException(UUID id) {
        super("Investment instrument not found: " + id);
    }
}
