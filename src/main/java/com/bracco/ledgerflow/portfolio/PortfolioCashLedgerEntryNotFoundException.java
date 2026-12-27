package com.bracco.ledgerflow.portfolio;

import java.util.UUID;

public class PortfolioCashLedgerEntryNotFoundException extends RuntimeException {
    public PortfolioCashLedgerEntryNotFoundException(UUID entryId) {
        super("Cash ledger entry not found: " + entryId);
    }
}
