package com.bracco.ledgerflow.instrument;

public class InstrumentAlreadyExistsException extends RuntimeException {

    public InstrumentAlreadyExistsException(String code) {
        super("An investment instrument with code '" + code + "' already exists");
    }
}
