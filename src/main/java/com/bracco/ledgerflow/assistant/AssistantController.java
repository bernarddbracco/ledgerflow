package com.bracco.ledgerflow.assistant;

import com.bracco.ledgerflow.assistant.dto.AssistantChatRequest;
import com.bracco.ledgerflow.assistant.dto.AssistantChatResponse;
import com.bracco.ledgerflow.user.CurrentUserService;
import jakarta.validation.Valid;
import java.time.Instant;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/assistant")
public class AssistantController {

    private final AiAssistantService assistantService;
    private final CurrentUserService currentUserService;

    public AssistantController(
            AiAssistantService assistantService,
            CurrentUserService currentUserService) {
        this.assistantService = assistantService;
        this.currentUserService = currentUserService;
    }

    @PostMapping("/chat")
    public AssistantChatResponse chat(
            @Valid @RequestBody AssistantChatRequest request,
            @AuthenticationPrincipal Object principal) {
        // Resolve the application user from the authenticated session. The model
        // receives only the user's message, never the internal user identifier.
        currentUserService.getAuthenticatedUser(principal);
        return new AssistantChatResponse(
                assistantService.answer(request.message()),
                Instant.now());
    }
}
