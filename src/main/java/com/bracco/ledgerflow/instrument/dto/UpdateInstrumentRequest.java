package com.bracco.ledgerflow.instrument.dto;

import com.bracco.ledgerflow.instrument.AssetClass;
import com.bracco.ledgerflow.instrument.FundType;
import com.bracco.ledgerflow.instrument.FundDomicile;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;

public record UpdateInstrumentRequest(
        @NotBlank
        @Size(max = 40)
        @Pattern(regexp = "[A-Za-z0-9][A-Za-z0-9._+-]{0,39}")
        String code,

        @NotBlank
        @Size(max = 150)
        String name,

        @NotNull
        AssetClass assetClass,

        @Pattern(regexp = "[A-Za-z]{3}", message = "Currency must be a 3-letter ISO code")
        String currency,

        @Pattern(regexp = "[A-Za-z0-9]{12}", message = "ISIN must contain 12 alphanumeric characters")
        String isin,

        @Size(max = 150)
        String issuer,

        @Size(max = 30)
        String exchange,

        LocalDate maturityDate,
        @jakarta.validation.constraints.DecimalMin("0.00000001")
        @jakarta.validation.constraints.Digits(integer = 16, fraction = 8)
        BigDecimal futuresPointValue,
        FundType fundType,
        FundDomicile fundDomicile,
        java.util.UUID issuerId,
        @Pattern(regexp = "|[0-9]{14}", message = "CNPJ must contain 14 digits")
        String cvmCnpj
) {
}
