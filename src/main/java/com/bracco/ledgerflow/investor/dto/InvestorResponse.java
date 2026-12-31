package com.bracco.ledgerflow.investor.dto;

import com.bracco.ledgerflow.investor.Investor;
import com.bracco.ledgerflow.investor.InvestorStatus;
import com.bracco.ledgerflow.investor.InvestorType;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

public record InvestorResponse(
        UUID id, InvestorType type, String name, String documentNumber,
        String email, String phone, String nationalityCountryCode, String taxResidenceCountryCode,
        String taxResidencyStatus, String foreignTaxId, String foreignTaxIdCountryCode,
        String taxJurisdictionStatus, String nonResidentRegime,
        String brazilianRepresentativeName, String brazilianCustodianName,
        String brazilianSettlementBankName, String brazilianRegistrationReference,
        String taxDocumentationReference, String legalEntityType, String brazilianTaxRegime, boolean taxTreatyBenefitClaimed, LocalDate taxProfileEffectiveFrom,
        InvestorStatus status, Instant createdAt, Instant updatedAt
) {
    private static String mask(String value) {
        if (value == null || value.isBlank()) return null;
        int visible = Math.min(4, value.length());
        return "*".repeat(value.length() - visible) + value.substring(value.length() - visible);
    }

    public static InvestorResponse from(Investor investor) {
        return new InvestorResponse(
                investor.getId(), investor.getType(), investor.getName(),
                mask(investor.getDocumentNumber()), investor.getEmail(), investor.getPhone(),
                investor.getNationalityCountryCode(), investor.getTaxResidenceCountryCode(), investor.getTaxResidencyStatus(),
                mask(investor.getForeignTaxId()), investor.getForeignTaxIdCountryCode(),
                investor.getTaxJurisdictionStatus(), investor.getNonResidentRegime(),
                investor.getBrazilianRepresentativeName(), investor.getBrazilianCustodianName(),
                investor.getBrazilianSettlementBankName(), investor.getBrazilianRegistrationReference(),
                investor.getTaxDocumentationReference(), investor.getLegalEntityType(), investor.getBrazilianTaxRegime(), investor.isTaxTreatyBenefitClaimed(),
                investor.getTaxProfileEffectiveFrom(), investor.getStatus(),
                investor.getCreatedAt(), investor.getUpdatedAt());
    }
}
