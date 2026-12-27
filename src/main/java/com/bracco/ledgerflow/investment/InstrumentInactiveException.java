package com.bracco.ledgerflow.investment;

import java.util.UUID;

public class InstrumentInactiveException extends RuntimeException {

    public InstrumentInactiveException(UUID instrumentId) {
        super("Inactive instruments cannot be used in new transactions: " + instrumentId);
    }
}
