package com.bracco.ledgerflow.marketdata.cvm;

public record CvmFundSyncResult(
        int monthsProcessed,
        int rowsFound,
        int imported,
        int unchanged,
        int duplicates,
        int skipped
) {
}
