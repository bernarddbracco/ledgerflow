package com.bracco.ledgerflow.referenceindex.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;

public record CreateReferenceIndexObservationRequest(
        @NotNull
        LocalDate referenceDate,

        @NotNull
        LocalDate publicationDate,

        @NotNull
        @DecimalMin(value = "-1.0", inclusive = false)
        BigDecimal value,

        @Min(1)
        @Max(366)
        Integer periodBusinessDays,

        @Size(max = 80)
        String source
) {
}
