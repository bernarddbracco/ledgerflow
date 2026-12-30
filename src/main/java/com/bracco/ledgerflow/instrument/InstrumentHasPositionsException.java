package com.bracco.ledgerflow.instrument;

public class InstrumentHasPositionsException extends RuntimeException {
    public InstrumentHasPositionsException() {
        super("Instrument cannot be removed while a portfolio has an open position");
    }
}
