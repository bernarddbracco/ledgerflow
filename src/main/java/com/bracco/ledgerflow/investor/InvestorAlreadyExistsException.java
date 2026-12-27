package com.bracco.ledgerflow.investor;

public class InvestorAlreadyExistsException extends RuntimeException {

    public InvestorAlreadyExistsException(String identifier) {
        super("An investor with identifier '" + identifier + "' already exists for this user");
    }
}
