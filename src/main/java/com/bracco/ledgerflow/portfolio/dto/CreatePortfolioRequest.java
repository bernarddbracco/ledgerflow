package com.bracco.ledgerflow.portfolio.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record CreatePortfolioRequest(
        @NotBlank
        @Size(max = 120)
        String name,

        @Size(max = 500)
        String description,

        @Pattern(regexp = "[A-Za-z]{3}", message = "Base currency must be a 3-letter ISO code")
        String baseCurrency
) {
}
