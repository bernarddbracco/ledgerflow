package com.bracco.ledgerflow.investment.dto;

import com.bracco.ledgerflow.investment.InvestmentTransactionSide;
import com.bracco.ledgerflow.investment.LotAllocationMethod;
import com.bracco.ledgerflow.investment.FixedIncomeContractTerms;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

public record CreateInvestmentTransactionRequest(
        @NotNull
        UUID portfolioId,

        @NotNull
        UUID instrumentId,

        @NotNull
        UUID accountId,

        @NotNull
        InvestmentTransactionSide side,

        @NotNull
        @DecimalMin("0.00000001")
        @Digits(integer = 16, fraction = 8)
        BigDecimal quantity,

        @NotNull
        @DecimalMin("0.00000001")
        @Digits(integer = 16, fraction = 8)
        BigDecimal unitPrice,

        @NotNull
        @DecimalMin("0.00")
        @Digits(integer = 16, fraction = 8)
        BigDecimal fees,

        @NotNull
        LocalDate tradeDate,

        @NotNull
        LocalDate settlementDate,

        LotAllocationMethod allocationMethod,

        FixedIncomeContractTerms fixedIncomeTerms,

        @DecimalMin("0.00000001")
        @Digits(integer = 16, fraction = 8)
        BigDecimal confirmedShortQuantity
) {
    public CreateInvestmentTransactionRequest(
            UUID portfolioId,
            UUID instrumentId,
            InvestmentTransactionSide side,
            BigDecimal quantity,
            BigDecimal unitPrice,
            BigDecimal fees,
            LocalDate tradeDate,
            LocalDate settlementDate,
            LotAllocationMethod allocationMethod,
            FixedIncomeContractTerms fixedIncomeTerms,
            BigDecimal confirmedShortQuantity) {
        this(portfolioId, instrumentId, null, side, quantity, unitPrice, fees,
                tradeDate, settlementDate, allocationMethod, fixedIncomeTerms, confirmedShortQuantity);
    }
}
