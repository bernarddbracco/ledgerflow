package com.bracco.ledgerflow.portfolio;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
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
        Instant updatedAt,
        String instrumentAlias,
        ValuationPriceSelection.Source priceSource,
        LocalDate priceReferenceDate
) {

    public static PortfolioPositionResponse from(PortfolioPosition position, String alias,
            java.util.Optional<PortfolioValuationService.Result> valuation) {
        var price = valuation.map(PortfolioValuationService.Result::price);
        var amounts = valuation.map(PortfolioValuationService.Result::valuation);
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
                price.map(ValuationPriceSelection.Observation::price).orElse(null),
                amounts.map(PositionValuation::marketValue).orElse(null),
                amounts.map(PositionValuation::unrealizedPnl).orElse(null),
                price.map(ValuationPriceSelection.Observation::effectiveAt).orElse(null),
                position.getCurrency(),
                position.getLastEventId(),
                position.getLastEventAt(),
                position.getUpdatedAt(),
                alias,
                price.map(ValuationPriceSelection.Observation::source).orElse(null),
                price.map(ValuationPriceSelection.Observation::referenceDate).orElse(null)
        );
    }
}
