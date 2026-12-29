package com.bracco.ledgerflow.assistant.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;

public record AssistantChatRequest(
        @NotBlank(message = "Message is required")
        @Size(max = 4000, message = "Message cannot exceed 4000 characters")
        String message,
        UUID portfolioId,
        @AssertTrue(message = "Consent to external AI processing is required")
        boolean dataProcessingConsent,
        @Size(max = 8, message = "At most 8 history messages are allowed")
        List<@Valid HistoryMessage> history
) {
    public record HistoryMessage(
            @NotNull Role role,
            @NotBlank @Size(max = 2000) String content
    ) {
    }

    public enum Role {
        USER,
        ASSISTANT
    }
}
