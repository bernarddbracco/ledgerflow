package com.bracco.ledgerflow.portfolio;

import java.time.LocalDate;
import java.util.List;

public record InvestmentTransactionReprocessingResult(
        int calculationRevision,
        String status,
        LocalDate reprocessedFrom,
        List<String> report
) {
}
