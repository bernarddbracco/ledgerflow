package com.bracco.ledgerflow.investment.dto;

import com.bracco.ledgerflow.investment.InvestmentTransaction;
import com.bracco.ledgerflow.investment.InvestmentTransactionSide;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

public record DependentInvestmentTransactionResponse(
        UUID id,
        String instrumentCode,
        LocalDate tradeDate,
        InvestmentTransactionSide side,
        BigDecimal quantity,
        int revision) {
    public static DependentInvestmentTransactionResponse from(InvestmentTransaction transaction) {
        return new DependentInvestmentTransactionResponse(
                transaction.getId(), transaction.getInstrument().getCode(),
                transaction.getTradeDate(), transaction.getSide(),
                transaction.getQuantity(), transaction.getRevision());
    }
}
