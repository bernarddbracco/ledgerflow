package com.bracco.ledgerflow.investment.dto;

import com.bracco.ledgerflow.investment.InvestmentLot;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

public record InvestmentLotResponse(
        UUID id,
        UUID portfolioId,
        UUID instrumentId,
        String instrumentCode,
        String instrumentName,
        String currency,
        String origin,
        LocalDate acquisitionDate,
        BigDecimal quantityOriginal,
        BigDecimal quantityRemaining,
        BigDecimal originalCostBasis,
        BigDecimal remainingCostBasis,
        BigDecimal acquisitionUnitPrice,
        String indexer,
        BigDecimal contractedRate,
        String contractedRateUnit,
        LocalDate issueDate,
        LocalDate accrualStartDate,
        LocalDate maturityDate,
        Integer couponPaymentsPerYear,
        BigDecimal preFixedRatePercent,
        String yieldDayBasis,
        String yieldRateConvention,
        String dayCountConvention,
        String amortizationType,
        UUID purchaseTransactionId
) {
    public static InvestmentLotResponse from(InvestmentLot lot) {
        return new InvestmentLotResponse(
                lot.getId(),
                lot.getPortfolio().getId(),
                lot.getInstrument().getId(),
                lot.getInstrument().getCode(),
                lot.getInstrument().getName(),
                lot.getInstrument().getCurrency(),
                lot.getOrigin().name(),
                lot.getAcquisitionDate(),
                lot.getQuantityOriginal(),
                lot.getQuantityRemaining(),
                lot.getOriginalCostBasis(),
                lot.getRemainingCostBasis(),
                lot.getAcquisitionUnitPrice(),
                lot.getIndexer(),
                lot.getContractedRate(),
                lot.getContractedRateUnit() == null ? null : lot.getContractedRateUnit().name(),
                lot.getIssueDate(),
                lot.getAccrualStartDate(),
                lot.getMaturityDate(),
                lot.getCouponPaymentsPerYear(),
                lot.getPreFixedRatePercent(),
                lot.getYieldDayBasis(),
                lot.getYieldRateConvention(),
                lot.getDayCountConvention(),
                lot.getAmortizationType(),
                lot.getPurchaseTransaction() == null ? null : lot.getPurchaseTransaction().getId()
        );
    }
}
