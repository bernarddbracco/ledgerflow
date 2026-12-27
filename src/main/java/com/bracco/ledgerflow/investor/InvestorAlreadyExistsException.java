package com.bracco.ledgerflow.investor;

public class InvestorAlreadyExistsException extends RuntimeException {

    public InvestorAlreadyExistsException() {
        super("An investor with this name or document number already exists for this user");
    }
}
