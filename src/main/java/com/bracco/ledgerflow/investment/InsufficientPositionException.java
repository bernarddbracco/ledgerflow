package com.bracco.ledgerflow.investment;

import java.util.UUID;

public class InsufficientPositionException extends RuntimeException {

    public InsufficientPositionException(UUID instrumentId) {
        super("Insufficient available quantity for instrument: " + instrumentId);
    }
}
