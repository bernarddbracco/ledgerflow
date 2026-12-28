package com.bracco.ledgerflow.portfolio.dto;

import com.bracco.ledgerflow.portfolio.Portfolio;
import com.bracco.ledgerflow.portfolio.PortfolioStatus;
import com.bracco.ledgerflow.investment.LotAllocationMethod;
import com.bracco.ledgerflow.investor.InvestorType;
import java.time.Instant;
import java.util.UUID;

public record PortfolioResponse(
        UUID id,
        String name,
        String description,
        String baseCurrency,
        String countryCode,
        PortfolioStatus status,
        LotAllocationMethod defaultLotAllocationMethod,
        UUID investorId,
        String investorName,
        InvestorType investorType,
        Instant createdAt,
        Instant updatedAt
) {

    public static PortfolioResponse from(Portfolio portfolio) {
        return new PortfolioResponse(
                portfolio.getId(),
                portfolio.getName(),
                portfolio.getDescription(),
                portfolio.getBaseCurrency(),
                portfolio.getCountryCode(),
                portfolio.getStatus(),
                portfolio.getDefaultLotAllocationMethod(),
                portfolio.getInvestor() == null ? null : portfolio.getInvestor().getId(),
                portfolio.getInvestor() == null ? null : portfolio.getInvestor().getName(),
                portfolio.getInvestor() == null ? null : portfolio.getInvestor().getType(),
                portfolio.getCreatedAt(),
                portfolio.getUpdatedAt()
        );
    }
}
