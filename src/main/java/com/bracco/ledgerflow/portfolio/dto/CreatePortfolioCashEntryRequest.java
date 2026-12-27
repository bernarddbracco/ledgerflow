package com.bracco.ledgerflow.portfolio.dto;

import com.bracco.ledgerflow.portfolio.PortfolioCashEntryType;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

public record CreatePortfolioCashEntryRequest(
        @NotNull PortfolioCashEntryType entryType,
        @NotNull LocalDate effectiveDate,
        @NotBlank @Size(min = 3, max = 3) String currency,
        @NotNull @DecimalMin("-9999999999999999.99999999")
                @DecimalMax("9999999999999999.99999999")
                @Digits(integer = 16, fraction = 8) BigDecimal amount,
        @Size(max = 500) String description,
        @NotBlank @Size(max = 500) String reason,
        UUID instrumentId,
        UUID sourceAccountId,
        UUID destinationAccountId
) {
    public CreatePortfolioCashEntryRequest(
            PortfolioCashEntryType entryType,
            LocalDate effectiveDate,
            String currency,
            BigDecimal amount,
            String description,
            String reason) {
        this(entryType, effectiveDate, currency, amount, description, reason, null, null, null);
    }
}
