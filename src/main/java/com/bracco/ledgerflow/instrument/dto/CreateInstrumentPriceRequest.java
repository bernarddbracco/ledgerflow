package com.bracco.ledgerflow.instrument.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;

public record CreateInstrumentPriceRequest(
        @NotNull
        @DecimalMin("0.00000001")
        @Digits(integer = 16, fraction = 8)
        BigDecimal price,

        @Pattern(regexp = "[A-Za-z]{3}", message = "Currency must be a 3-letter ISO code")
        String currency,

        @NotBlank
        @Size(max = 40)
        String source,

        @NotNull
        Instant effectiveAt
) {
}
