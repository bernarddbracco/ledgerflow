package com.bracco.ledgerflow.investment.dto;

import com.bracco.ledgerflow.investment.InvestmentTransaction;
import com.bracco.ledgerflow.investment.InvestmentTransactionSide;
import com.bracco.ledgerflow.investment.InvestmentTransactionStatus;
import com.bracco.ledgerflow.investment.LotAllocationMethod;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

public record InvestmentTransactionResponse(
        UUID id,
        UUID portfolioId,
        String portfolioName,
        UUID instrumentId,
        String instrumentCode,
        String instrumentName,
        UUID accountId,
        String accountNumber,
        String accountHolder,
        String institutionName,
        InvestmentTransactionSide side,
        BigDecimal quantity,
        BigDecimal unitPrice,
        BigDecimal fees,
        BigDecimal grossAmount,
        BigDecimal netAmount,
        String currency,
        LocalDate tradeDate,
        LocalDate settlementDate,
        InvestmentTransactionStatus status,
        int revision,
        LotAllocationMethod allocationMethod,
        Instant createdAt,
        BigDecimal calculatedIncomeTaxAmount,
        BigDecimal calculatedIofAmount,
        BigDecimal manualIncomeTaxAmount,
        BigDecimal manualIofAmount
) {

    public static InvestmentTransactionResponse from(InvestmentTransaction transaction) {
        return new InvestmentTransactionResponse(
                transaction.getId(),
                transaction.getPortfolio().getId(),
                transaction.getPortfolio().getName(),
                transaction.getInstrument().getId(),
                transaction.getInstrument().getCode(),
                transaction.getInstrument().getName(),
                transaction.getSettlementAccount() == null ? null : transaction.getSettlementAccount().getId(),
                transaction.getSettlementAccount() == null ? null : transaction.getSettlementAccount().getAccountNumber(),
                transaction.getSettlementAccount() == null ? null : transaction.getSettlementAccount().getAccountHolder(),
                transaction.getSettlementAccount() == null ? null : transaction.getSettlementAccount().getInstitution().getName(),
                transaction.getSide(),
                transaction.getQuantity(),
                transaction.getUnitPrice(),
                transaction.getFees(),
                transaction.getGrossAmount(),
                transaction.getNetAmount(),
                transaction.getCurrency(),
                transaction.getTradeDate(),
                transaction.getSettlementDate(),
                transaction.getStatus(),
                transaction.getRevision(),
                transaction.getAllocationMethod(),
                transaction.getCreatedAt(),
                null, null, null, null
        );
    }
    public InvestmentTransactionResponse withTaxAssessment(
            BigDecimal calculatedIncomeTax, BigDecimal calculatedIof,
            BigDecimal manualIncomeTax, BigDecimal manualIof) {
        return new InvestmentTransactionResponse(id, portfolioId, portfolioName, instrumentId,
                instrumentCode, instrumentName, accountId, accountNumber, accountHolder, institutionName,
                side, quantity, unitPrice, fees, grossAmount, netAmount, currency, tradeDate,
                settlementDate, status, revision, allocationMethod, createdAt,
                calculatedIncomeTax, calculatedIof, manualIncomeTax, manualIof);
    }

}
