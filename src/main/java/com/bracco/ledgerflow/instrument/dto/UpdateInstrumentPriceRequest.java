package com.bracco.ledgerflow.instrument.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;

public record UpdateInstrumentPriceRequest(
        @NotNull
        @DecimalMin("0.00000001")
        @Digits(integer = 16, fraction = 8)
        BigDecimal price,

        @NotBlank
        @Size(max = 500)
        String reason
) {
}
