package com.bracco.ledgerflow.investment;

public record InvestmentTransactionResult(
        InvestmentTransaction transaction,
        boolean replayed
) {
}
