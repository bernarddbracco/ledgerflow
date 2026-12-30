package com.bracco.ledgerflow.issuer.dto;

import com.bracco.ledgerflow.issuer.Issuer;
import java.util.UUID;

public record IssuerResponse(UUID id, String code, String name, boolean federal, String countryCode) {
    public static IssuerResponse from(Issuer issuer) {
        return new IssuerResponse(issuer.getId(), issuer.getCode(), issuer.getName(), issuer.isFederal(), issuer.getCountryCode());
    }
}