package com.bracco.ledgerflow.lending.dto;

import com.bracco.ledgerflow.lending.SecuritiesLendingContract;
import com.bracco.ledgerflow.lending.LendingDirection;
import com.bracco.ledgerflow.lending.SecuritiesLendingStatus;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

public record SecuritiesLendingResponse(
        UUID id,
        UUID portfolioId,
        UUID instrumentId,
        String instrumentCode,
        String instrumentName,
        UUID accountId,
        String accountNumber,
        String institutionName,
        LendingDirection direction,
        BigDecimal quantity,
        BigDecimal annualFeeRate,
        BigDecimal collateralPercent,
        LocalDate startDate,
        LocalDate endDate,
        String counterparty,
        String contractReference,
        String notes,
        SecuritiesLendingStatus status,
        String closeReason,
        Instant createdAt,
        Instant closedAt
) {
    public static SecuritiesLendingResponse from(SecuritiesLendingContract contract) {
        return new SecuritiesLendingResponse(
                contract.getId(), contract.getPortfolio().getId(), contract.getInstrument().getId(),
                contract.getInstrument().getCode(), contract.getInstrument().getName(),
                contract.getSettlementAccount().getId(), contract.getSettlementAccount().getAccountNumber(),
                contract.getSettlementAccount().getInstitution().getName(), contract.getDirection(),
                contract.getQuantity(), contract.getAnnualFeeRate(), contract.getCollateralPercent(),
                contract.getStartDate(), contract.getEndDate(), contract.getCounterparty(),
                contract.getContractReference(), contract.getNotes(), contract.getStatus(),
                contract.getCloseReason(), contract.getCreatedAt(), contract.getClosedAt());
    }
}
