package com.bracco.ledgerflow.investment.dto;

import com.bracco.ledgerflow.investment.InvestmentTransactionSide;
import com.bracco.ledgerflow.investment.LotAllocationMethod;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;

public record CorrectInvestmentTransactionRequest(
        @Min(1) int expectedRevision,
        @NotNull InvestmentTransactionSide side,
        @NotNull @DecimalMin("0.00000001") @Digits(integer = 16, fraction = 8) BigDecimal quantity,
        @NotNull @DecimalMin("0.00000001") @Digits(integer = 16, fraction = 8) BigDecimal unitPrice,
        @NotNull @DecimalMin("0.00") @Digits(integer = 16, fraction = 8) BigDecimal fees,
        @NotNull LocalDate tradeDate,
        @NotNull LocalDate settlementDate,
        LotAllocationMethod allocationMethod,
        @NotBlank @Size(max = 500) String reason,
        @DecimalMin("0.00000001") @Digits(integer = 16, fraction = 8) BigDecimal confirmedShortQuantity,
        @DecimalMin("0.00") @Digits(integer = 16, fraction = 8) BigDecimal manualIncomeTaxAmount,
        @DecimalMin("0.00") @Digits(integer = 16, fraction = 8) BigDecimal manualIofAmount,
        @Size(max = 1500) String taxEvidenceReference,
        boolean clearManualTaxOverride
) {
}
