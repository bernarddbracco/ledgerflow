package com.bracco.ledgerflow.portfolio;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record PortfolioPositionResponse(
        UUID id,
        UUID portfolioId,
        UUID instrumentId,
        String instrumentCode,
        String instrumentName,
        String assetClass,
        BigDecimal quantity,
        BigDecimal averageCost,
        BigDecimal costBasis,
        BigDecimal realizedPnl,
        BigDecimal marketPrice,
        BigDecimal marketValue,
        BigDecimal unrealizedPnl,
        Instant priceAt,
        String currency,
        UUID lastEventId,
        Instant lastEventAt,
        Instant updatedAt
) {

    public static PortfolioPositionResponse from(PortfolioPosition position) {
        return new PortfolioPositionResponse(
                position.getId(),
                position.getPortfolio().getId(),
                position.getInstrument().getId(),
                position.getInstrument().getCode(),
                position.getInstrument().getName(),
                position.getInstrument().getAssetClass().name(),
                position.getQuantity(),
                position.getAverageCost(),
                position.getCostBasis(),
                position.getRealizedPnl(),
                position.getMarketPrice(),
                position.getMarketValue(),
                position.getUnrealizedPnl(),
                position.getPriceAt(),
                position.getCurrency(),
                position.getLastEventId(),
                position.getLastEventAt(),
                position.getUpdatedAt()
        );
    }
}
