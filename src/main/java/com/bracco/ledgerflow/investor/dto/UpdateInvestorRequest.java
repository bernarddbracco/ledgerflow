package com.bracco.ledgerflow.investor.dto;

import com.bracco.ledgerflow.investor.InvestorType;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record UpdateInvestorRequest(
        @NotNull
        InvestorType type,

        @NotBlank
        @Size(max = 150)
        String name,

        @Size(max = 20)
        String documentNumber,

        @Email
        @Size(max = 254)
        String email,

        @Size(max = 30)
        String phone
) {
}
