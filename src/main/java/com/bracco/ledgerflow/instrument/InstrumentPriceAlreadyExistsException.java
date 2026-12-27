package com.bracco.ledgerflow.instrument;

public class InstrumentPriceAlreadyExistsException extends RuntimeException {

    public InstrumentPriceAlreadyExistsException() {
        super("A price snapshot already exists for this instrument, source and effective timestamp");
    }
}
