package com.bracco.ledgerflow.investment;

import com.bracco.ledgerflow.investment.dto.DependentInvestmentTransactionResponse;
import java.util.List;

public class DependentInvestmentTransactionsException extends RuntimeException {
    private final List<DependentInvestmentTransactionResponse> dependentTransactions;

    public DependentInvestmentTransactionsException(List<DependentInvestmentTransactionResponse> dependentTransactions) {
        super("Later operations for this asset depend on the selected date. Confirm their cancellation to continue.");
        this.dependentTransactions = List.copyOf(dependentTransactions);
    }

    public List<DependentInvestmentTransactionResponse> getDependentTransactions() {
        return dependentTransactions;
    }
}
