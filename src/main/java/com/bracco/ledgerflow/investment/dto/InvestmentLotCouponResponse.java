package com.bracco.ledgerflow.investment.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

public record InvestmentLotCouponResponse(
        UUID id,
        UUID investmentLotId,
        int couponNumber,
        LocalDate paymentDate,
        BigDecimal amortizationPercent,
        String amortizationBasis,
        boolean interestReincorporated
) {
}
