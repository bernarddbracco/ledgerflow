package com.bracco.ledgerflow.instrument;

public class InstrumentSharedException extends RuntimeException {
    public InstrumentSharedException() {
        super("This instrument is used in another user's portfolio and its shared master data cannot be edited");
    }
}
