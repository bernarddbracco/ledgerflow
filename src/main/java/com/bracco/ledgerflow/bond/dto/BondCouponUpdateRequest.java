package com.bracco.ledgerflow.bond.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;
import java.time.LocalDate;

public record BondCouponUpdateRequest(
        @NotNull LocalDate paymentDate,
        @NotNull @DecimalMin("0.000000") @DecimalMax("100.000000") @Digits(integer = 3, fraction = 6) BigDecimal amortizationPercent,
        @NotNull String amortizationBasis,
        boolean interestReincorporated
) {
}
