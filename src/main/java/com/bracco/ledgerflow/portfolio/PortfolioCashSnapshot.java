package com.bracco.ledgerflow.portfolio;

import com.github.f4b6a3.uuid.UuidCreator;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

@Entity
@Table(name = "portfolio_cash_snapshots")
public class PortfolioCashSnapshot {
    @Id
    @Column(nullable = false, updatable = false)
    private UUID id = UuidCreator.getTimeOrderedEpoch();

    @Column(name = "portfolio_id", nullable = false)
    private UUID portfolioId;

    @Column(name = "reference_date", nullable = false)
    private LocalDate referenceDate;

    @Column(nullable = false, length = 3)
    private String currency;

    @Column(name = "opening_balance", nullable = false, precision = 24, scale = 8)
    private BigDecimal openingBalance;

    @Column(nullable = false, precision = 24, scale = 8)
    private BigDecimal inflows;

    @Column(nullable = false, precision = 24, scale = 8)
    private BigDecimal outflows;

    @Column(name = "closing_balance", nullable = false, precision = 24, scale = 8)
    private BigDecimal closingBalance;

    @Column(name = "calculation_version", nullable = false)
    private int calculationVersion = 1;

    @Column(name = "calculated_at", nullable = false)
    private Instant calculatedAt;

    protected PortfolioCashSnapshot() {
    }
}
