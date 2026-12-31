package com.bracco.ledgerflow.investor.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;

public record InvestorTaxSettingsRequest(
        @NotNull Boolean incomeTaxEnabled,
        @NotNull Boolean iofEnabled,
        @NotNull LocalDate effectiveFrom,
        LocalDate effectiveTo,
        @Size(max = 500) String reason,
        @Size(max = 1000) String evidenceReference
) { }

