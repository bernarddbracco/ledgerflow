package com.bracco.ledgerflow.portfolio;

import com.github.f4b6a3.uuid.UuidCreator;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

@Entity
@Table(name = "portfolio_cash_ledger_entries")
public class PortfolioCashLedgerEntry {
    @Id
    @Column(nullable = false, updatable = false)
    private UUID id = UuidCreator.getTimeOrderedEpoch();

    @Column(name = "owner_id", nullable = false)
    private UUID ownerId;

    @Column(name = "portfolio_id", nullable = false)
    private UUID portfolioId;

    @Column(nullable = false, length = 3)
    private String currency;

    @Column(name = "entry_type", nullable = false, length = 24)
    private String entryType;

    @Column(name = "effective_date", nullable = false)
    private LocalDate effectiveDate;

    @Column(name = "signed_amount", nullable = false, precision = 24, scale = 8)
    private BigDecimal signedAmount;

    @Column(length = 500)
    private String description;

    @Column(name = "instrument_id")
    private UUID instrumentId;

    @Column(name = "source_account_id")
    private UUID sourceAccountId;

    @Column(name = "destination_account_id")
    private UUID destinationAccountId;

    @Column(name = "source_transaction_id")
    private UUID sourceTransactionId;

    @Column(name = "reverses_entry_id")
    private UUID reversesEntryId;

    @Column(name = "correction_group_id")
    private UUID correctionGroupId;

    @Column(nullable = false, length = 150)
    private String actor;

    @Column(nullable = false, length = 500)
    private String reason;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected PortfolioCashLedgerEntry() {
    }

    @PrePersist
    protected void onCreate() {
        if (createdAt == null) createdAt = Instant.now();
    }
}
