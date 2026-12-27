package com.bracco.ledgerflow.institution;

import java.time.LocalDate;
import java.util.UUID;

public record FinancialInstitutionResponse(
        UUID id,
        String compeCode,
        String ispb,
        String shortName,
        String name,
        boolean participatesCompe,
        String catalogSource,
        LocalDate sourceUpdatedAt
) {
    public static FinancialInstitutionResponse from(FinancialInstitution institution) {
        return new FinancialInstitutionResponse(
                institution.getId(), institution.getCompeCode(), institution.getIspb(),
                institution.getShortName(), institution.getName(), institution.isParticipatesCompe(),
                institution.getCatalogSource(), institution.getSourceUpdatedAt());
    }
}
