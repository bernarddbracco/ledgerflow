package com.bracco.ledgerflow.assistant.dto;

import java.time.Instant;

public record AssistantChatResponse(
        String answer,
        Instant generatedAt
) {
}
