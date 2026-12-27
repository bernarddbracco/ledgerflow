package com.bracco.ledgerflow.investment;

public class InvestmentTransactionRevisionConflictException extends RuntimeException {
    public InvestmentTransactionRevisionConflictException(int expectedRevision, int actualRevision) {
        super("This operation was already corrected. Expected revision " + expectedRevision
                + " but the current revision is " + actualRevision + ". Reload before correcting again.");
    }
}
