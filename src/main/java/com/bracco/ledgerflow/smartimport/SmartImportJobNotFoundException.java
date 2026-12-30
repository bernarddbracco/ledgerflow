package com.bracco.ledgerflow.smartimport;

import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

@ResponseStatus(HttpStatus.NOT_FOUND)
public class SmartImportJobNotFoundException extends RuntimeException {

    public SmartImportJobNotFoundException(UUID id) {
        super("Smart Import job not found: " + id);
    }
}
