package com.bracco.ledgerflow.lending.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record CloseSecuritiesLendingRequest(
        @NotBlank @Size(max = 500) String reason
) {}
