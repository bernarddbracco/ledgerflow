package com.bracco.ledgerflow.issuer.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record CreateIssuerRequest(
        @NotBlank @Size(max = 40) @Pattern(regexp = "[A-Za-z0-9][A-Za-z0-9._-]{0,39}") String code,
        @NotBlank @Size(max = 150) String name,
        boolean federal,
        @Pattern(regexp = "[A-Za-z]{2}") String countryCode
) {}