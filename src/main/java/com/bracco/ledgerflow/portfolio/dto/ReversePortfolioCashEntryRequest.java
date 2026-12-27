package com.bracco.ledgerflow.portfolio.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;

public record ReversePortfolioCashEntryRequest(
        @NotNull LocalDate effectiveDate,
        @NotBlank @Size(max = 500) String reason
) {
}
