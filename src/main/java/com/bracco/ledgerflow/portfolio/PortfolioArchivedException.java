package com.bracco.ledgerflow.portfolio;

public class PortfolioArchivedException extends RuntimeException {

    public PortfolioArchivedException() {
        super("Archived portfolios cannot be changed");
    }
}
