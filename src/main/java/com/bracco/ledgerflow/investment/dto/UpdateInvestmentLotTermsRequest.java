package com.bracco.ledgerflow.investment.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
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

        LocalDate maturityDate,

        String dayCountConvention,

        String amortizationType
) {
}
