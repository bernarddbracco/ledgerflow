package com.bracco.ledgerflow.portfolio;

public enum PortfolioSnapshotTriggerType {
    SCHEDULED,
    MANUAL,
    BACKFILL,
    TRANSACTION_CORRECTION,
    TRANSACTION_CANCELLATION,
    PRICE_CORRECTION,
    FX_CORRECTION,
    CORPORATE_ACTION,
    RULE_CHANGE,
    ADMINISTRATIVE
}
