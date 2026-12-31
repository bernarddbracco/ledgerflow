package com.bracco.ledgerflow.assistant.dto;

import com.bracco.ledgerflow.assistant.dto.AssistantChatRequest.HistoryMessage;
import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;

public record SupportChatRequest(
        @NotBlank @Size(max = 4000) String message,
        @Size(max = 8) List<@Valid HistoryMessage> history,
        @AssertTrue(message = "Consent to external AI processing is required") boolean dataProcessingConsent,
        @Pattern(regexp = "en|pt-BR|fr-FR") String locale
) {
    public SupportChatRequest {
        if (locale == null || locale.isBlank()) locale = "pt-BR";
    }
}