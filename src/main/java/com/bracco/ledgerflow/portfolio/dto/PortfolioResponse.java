package com.bracco.ledgerflow.portfolio.dto;

import com.bracco.ledgerflow.portfolio.Portfolio;
import com.bracco.ledgerflow.portfolio.PortfolioStatus;
import java.time.Instant;
import java.util.UUID;

public record PortfolioResponse(
        UUID id,
        String name,
        String description,
        String baseCurrency,
        PortfolioStatus status,
        Instant createdAt,
        Instant updatedAt
) {

    public static PortfolioResponse from(Portfolio portfolio) {
        return new PortfolioResponse(
                portfolio.getId(),
                portfolio.getName(),
                portfolio.getDescription(),
                portfolio.getBaseCurrency(),
                portfolio.getStatus(),
                portfolio.getCreatedAt(),
                portfolio.getUpdatedAt()
        );
    }
}
