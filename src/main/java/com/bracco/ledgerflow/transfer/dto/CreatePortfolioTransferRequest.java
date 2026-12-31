package com.bracco.ledgerflow.transfer.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

public record CreatePortfolioTransferRequest(
        @NotNull UUID sourcePortfolioId,
        @NotNull UUID destinationPortfolioId,
        @NotNull LocalDate effectiveDate,
        @NotBlank @Size(min = 3, max = 3) String currency,
        @NotNull @DecimalMin("0.01") @Digits(integer = 16, fraction = 2) BigDecimal amount,
        @Size(max = 500) String description,
        @NotBlank @Size(max = 500) String reason
) { }
