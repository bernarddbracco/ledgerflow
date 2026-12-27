package com.bracco.ledgerflow.account.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import com.bracco.ledgerflow.account.AccountType;
import java.util.UUID;

import java.math.BigDecimal;

public record CreateAccountRequest(

        @NotBlank
        @Size(max = 50)
        String accountNumber,

        @NotBlank
        @Size(max = 150)
        String accountHolder,

        @NotNull
        @DecimalMin("0.00")
        BigDecimal initialBalance,

        @NotNull UUID institutionId,

        @NotBlank @Size(min = 3, max = 3) String currency,

        @NotNull AccountType accountType

) {
    public CreateAccountRequest(String accountNumber, String accountHolder, BigDecimal initialBalance) {
        this(accountNumber, accountHolder, initialBalance, null, "BRL", AccountType.CHECKING);
    }
}