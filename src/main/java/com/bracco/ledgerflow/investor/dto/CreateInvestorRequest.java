package com.bracco.ledgerflow.investor.dto;

import com.bracco.ledgerflow.investor.InvestorType;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;

public record CreateInvestorRequest(
        @NotNull InvestorType type,
        @NotBlank @Size(max = 150) String name,
        @Size(max = 20) String documentNumber,
        @Email @Size(max = 254) String email,
        @Size(max = 30) String phone,
        @Pattern(regexp = "[A-Za-z]{2}") String nationalityCountryCode,
        @Pattern(regexp = "[A-Za-z]{2}") String taxResidenceCountryCode,
        String taxResidencyStatus,
        @Size(max = 80) String foreignTaxId,
        @Pattern(regexp = "[A-Za-z]{2}") String foreignTaxIdCountryCode,
        String taxJurisdictionStatus,
        String nonResidentRegime,
        @Size(max = 150) String brazilianRepresentativeName,
        @Size(max = 150) String brazilianCustodianName,
        @Size(max = 150) String brazilianSettlementBankName,
        @Size(max = 100) String brazilianRegistrationReference,
        @Size(max = 1000) String taxDocumentationReference,
        String legalEntityType,
        String brazilianTaxRegime,
        Boolean taxTreatyBenefitClaimed,
        LocalDate taxProfileEffectiveFrom
) { }
