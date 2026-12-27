package com.bracco.ledgerflow.investor;

public class InvestorArchivedException extends RuntimeException {

    public InvestorArchivedException() {
        super("Archived investors cannot be modified or assigned to new portfolios");
    }
}
