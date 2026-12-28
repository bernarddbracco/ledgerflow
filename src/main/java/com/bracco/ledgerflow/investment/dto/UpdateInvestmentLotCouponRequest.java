package com.bracco.ledgerflow.investment.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;
import java.time.LocalDate;

public record UpdateInvestmentLotCouponRequest(
        @NotNull LocalDate paymentDate,
        @NotNull @DecimalMin("0.0") @DecimalMax("100.0") BigDecimal amortizationPercent,
        @NotBlank String amortizationBasis,
        @NotNull Boolean interestReincorporated
) {
}
