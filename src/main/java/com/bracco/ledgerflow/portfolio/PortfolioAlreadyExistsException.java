package com.bracco.ledgerflow.portfolio;

public class PortfolioAlreadyExistsException extends RuntimeException {

    public PortfolioAlreadyExistsException(String name) {
        super("A portfolio named '" + name + "' already exists");
    }
}
