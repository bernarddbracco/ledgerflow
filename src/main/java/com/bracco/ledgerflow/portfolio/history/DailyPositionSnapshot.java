package com.bracco.ledgerflow.portfolio.history;

import com.bracco.ledgerflow.portfolio.PortfolioSnapshotQualityStatus;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.Instant;
import java.util.UUID;

/** Immutable in-memory result of reconstructing one instrument at one date. */
public record DailyPositionSnapshot(
        UUID instrumentId,
        LocalDate referenceDate,
        String currency,
        BigDecimal quantity,
        BigDecimal averageCost,
        BigDecimal costBasis,
        BigDecimal closingPrice,
        BigDecimal marketValue,
        BigDecimal realizedPnl,
        BigDecimal unrealizedPnl,
        BigDecimal purchaseAmount,
        BigDecimal saleAmount,
        BigDecimal interestIncomeReceived,
        BigDecimal principalReturned,
        BigDecimal otherCashDistributionsReceived,
        BigDecimal cashDistributionsReceivedAmount,
        UUID priceObservationId,
        LocalDate priceReferenceDate,
        String priceSource,
        Instant priceEffectiveAt,
        Instant priceRecordedAt,
        PortfolioSnapshotQualityStatus qualityStatus,
        int sourceEventCount,
        UUID lastSourceEventId,
        String sourceEventFingerprint) {
}
