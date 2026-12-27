package com.bracco.ledgerflow.investment.dto;

import java.time.LocalDate;
import java.util.List;

public record CorrectInvestmentTransactionResponse(
        InvestmentTransactionResponse transaction,
        int calculationRevision,
        String reprocessingStatus,
        LocalDate reprocessedFrom,
        List<String> report
) {
}
