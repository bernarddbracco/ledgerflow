package com.bracco.ledgerflow.portfolio;

import java.util.UUID;

public class PortfolioNotFoundException extends RuntimeException {

    public PortfolioNotFoundException(UUID id) {
        super("Portfolio not found: " + id);
    }
}
