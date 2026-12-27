package com.bracco.ledgerflow.investment;

import java.util.UUID;

public class InvestmentTransactionNotFoundException extends RuntimeException {

    public InvestmentTransactionNotFoundException(UUID id) {
        super("Investment transaction not found: " + id);
    }
}
