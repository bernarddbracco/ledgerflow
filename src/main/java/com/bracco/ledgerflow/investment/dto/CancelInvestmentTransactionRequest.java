package com.bracco.ledgerflow.investment.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record CancelInvestmentTransactionRequest(
        @Min(1) int expectedRevision,
        @NotBlank @Size(max = 500) String reason
) {
}
