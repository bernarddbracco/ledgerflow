package com.bracco.ledgerflow.smartimport;

import java.util.UUID;

public class SmartImportJobNotFoundException extends RuntimeException {

    public SmartImportJobNotFoundException(UUID id) {
        super("Smart Import job not found: " + id);
    }
}
