package com.bracco.ledgerflow.assistant.dto;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record SupportDraftRequest(
        @NotBlank @Pattern(regexp = "QUESTION|BUG_REPORT|FEATURE_REQUEST") String category,
        @NotBlank @Size(max = 12000) String conversation,
        @AssertTrue(message = "Consent to external AI processing is required") boolean dataProcessingConsent,
        @Pattern(regexp = "en|pt-BR|fr-FR") String locale
) {
    public SupportDraftRequest {
        if (locale == null || locale.isBlank()) locale = "pt-BR";
    }
}