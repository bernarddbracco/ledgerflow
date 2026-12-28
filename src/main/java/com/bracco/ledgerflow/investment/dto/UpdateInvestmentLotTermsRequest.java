package com.bracco.ledgerflow.investment.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;

public record UpdateInvestmentLotTermsRequest(
        @Size(max = 30)
        @Pattern(regexp = "^[A-Za-z0-9_+.-]*$")
        String indexer,

        @DecimalMin("0.0")
        @Digits(integer = 8, fraction = 10)
        BigDecimal contractedRate,

        String contractedRateUnit,

        LocalDate issueDate,

        LocalDate accrualStartDate,

        LocalDate maturityDate,

        @Min(0)
        @Max(12)
        Integer couponPaymentsPerYear,

        @DecimalMin("0.0")
        @Digits(integer = 8, fraction = 10)
        BigDecimal preFixedRatePercent,

        String yieldDayBasis,

        String yieldRateConvention,

        String dayCountConvention,

        String amortizationType
) {
    public UpdateInvestmentLotTermsRequest(
            String indexer,
            BigDecimal contractedRate,
            String contractedRateUnit,
            LocalDate maturityDate,
            String dayCountConvention,
            String amortizationType) {
        this(indexer, contractedRate, contractedRateUnit, null, null, maturityDate,
                null, null, null, null, dayCountConvention, amortizationType);
    }
}
