package com.bracco.ledgerflow.bond;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;

public record UpdateBondPaymentActualTaxRequest(
        @NotNull @DecimalMin("0") @Digits(integer = 16, fraction = 8) BigDecimal actualIr,
        @NotNull @DecimalMin("0") @Digits(integer = 16, fraction = 8) BigDecimal actualIof,
        @NotBlank @Size(max = 30) String sourceType,
        @NotBlank @Size(max = 1000) String reason,
        @Size(max = 1500) String evidenceReference
) {
}
