package com.bracco.ledgerflow.marketdata.tesouro;

import java.time.LocalDate;

public record TreasuryDirectSyncResult(
        LocalDate referenceDate,
        int rowsFound,
        int imported,
        int duplicates,
        int skipped
) {
}
