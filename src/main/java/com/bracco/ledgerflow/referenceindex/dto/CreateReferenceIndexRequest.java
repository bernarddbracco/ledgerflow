package com.bracco.ledgerflow.referenceindex.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record CreateReferenceIndexRequest(
        @NotBlank
        @Size(max = 30)
        @Pattern(regexp = "^[A-Za-z0-9_+.-]+$")
        String code,

        @NotBlank
        @Size(max = 120)
        String name,

        @NotBlank
        @Pattern(regexp = "^(DAILY|MONTHLY)$")
        String periodicity,

        @NotBlank
        @Pattern(regexp = "^(PERIOD_RATE|ANNUALIZED_RATE)$")
        String rateBasis,

        Boolean referencePreviousMonth,

        @Size(max = 80)
        String source
) {
}
