package com.bracco.ledgerflow.bond;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

public record CreateBondPaymentEventRequest(
        @NotNull UUID instrumentId,
        UUID couponId,
        @NotNull EventType eventType,
        @NotBlank @Size(max = 200) String nickname,
        @NotNull LocalDate paymentDate,
        @DecimalMin("0") @Digits(integer = 16, fraction = 8) BigDecimal interestPu,
        @DecimalMin("0") @Digits(integer = 16, fraction = 8) BigDecimal amortizedPu,
        @DecimalMin("0.00000001") @Digits(integer = 16, fraction = 8) BigDecimal maturityPu,
        Boolean interestReincorporated,
        String taxRegime
) {
    public enum EventType {
        COUPON,
        AMORTIZATION,
        MATURITY
    }
}
