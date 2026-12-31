package com.bracco.ledgerflow.portfolio.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.UUID;

public record UpdatePortfolioRequest(
        @NotBlank
        @Size(max = 120)
        String name,

        @Size(max = 500)
        String description,

        @NotBlank
        @Pattern(regexp = "[A-Za-z]{3}", message = "Base currency must be a 3-letter ISO code")
        String baseCurrency,

        @NotBlank
        @Pattern(regexp = "[A-Za-z]{2}", message = "Country must be a 2-letter ISO 3166-1 alpha-2 code")
        String countryCode,

        @NotNull(message = "Investor is required")
        UUID investorId
) {
}
