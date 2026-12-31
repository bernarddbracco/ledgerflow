package com.bracco.ledgerflow.assistant.dto;

import java.time.Instant;

public record SupportEmailResponse(String message, Instant sentAt) {
}