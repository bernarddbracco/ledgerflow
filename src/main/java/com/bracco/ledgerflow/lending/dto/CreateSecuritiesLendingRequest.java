package com.bracco.ledgerflow.lending.dto;

import com.bracco.ledgerflow.lending.LendingDirection;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

public record CreateSecuritiesLendingRequest(
        @NotNull UUID portfolioId,
        @NotNull UUID instrumentId,
        @NotNull UUID accountId,
        @NotNull LendingDirection direction,
        @NotNull @DecimalMin("0.00000001") @Digits(integer = 16, fraction = 8) BigDecimal quantity,
        @NotNull @DecimalMin("0.00000001") @Digits(integer = 8, fraction = 8) BigDecimal annualFeeRate,
        @DecimalMin("0.00000000") @Digits(integer = 8, fraction = 8) BigDecimal collateralPercent,
        @NotNull LocalDate startDate,
        LocalDate endDate,
        @Size(max = 150) String counterparty,
        @Size(max = 100) String contractReference,
        @Size(max = 500) String notes
) {}
