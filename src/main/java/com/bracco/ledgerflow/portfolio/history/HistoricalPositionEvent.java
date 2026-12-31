package com.bracco.ledgerflow.portfolio.history;

import java.time.LocalDate;
import java.time.Instant;
import java.util.UUID;

/** Common deterministic identity and ordering contract for historical source events. */
public sealed interface HistoricalPositionEvent
        permits HistoricalPositionMovement, HistoricalInvestmentTransaction {
    UUID id();
    UUID instrumentId();
    LocalDate effectiveDate();
    int orderingPriority();
    int sourceRevision();
    String currency();
    default Instant sourceRecordedAt() { return Instant.EPOCH; }
}
