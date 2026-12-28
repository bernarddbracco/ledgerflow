package com.bracco.ledgerflow.bond.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

public record BondCouponResponse(
        UUID id,
        String code,
        LocalDate maturityDate,
        int couponNumber,
        LocalDate paymentDate,
        BigDecimal amortizationPercent,
        String amortizationBasis,
        boolean interestReincorporated
) {
}
