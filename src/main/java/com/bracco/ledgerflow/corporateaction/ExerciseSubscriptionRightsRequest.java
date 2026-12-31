package com.bracco.ledgerflow.corporateaction;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

public record ExerciseSubscriptionRightsRequest(
        @NotNull UUID portfolioId,
        @NotNull @DecimalMin("0.00000001") @Digits(integer = 16, fraction = 8) BigDecimal quantity,
        @DecimalMin("0") @Digits(integer = 16, fraction = 8) BigDecimal fees,
        @NotNull LocalDate tradeDate,
        @NotNull LocalDate settlementDate
) {
}
