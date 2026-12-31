package com.bracco.ledgerflow.assistant.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record SupportEmailRequest(
        @NotBlank @Pattern(regexp = "QUESTION|BUG_REPORT|FEATURE_REQUEST") String category,
        @NotBlank @Size(max = 180) String subject,
        @NotBlank @Size(max = 12000) String body
) {
}