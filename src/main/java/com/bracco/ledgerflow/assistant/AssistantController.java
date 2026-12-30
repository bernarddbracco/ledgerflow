package com.bracco.ledgerflow.assistant;

import com.bracco.ledgerflow.assistant.dto.AssistantChatRequest;
import com.bracco.ledgerflow.assistant.dto.AssistantChatResponse;
import com.bracco.ledgerflow.user.CurrentUserService;
import com.bracco.ledgerflow.user.User;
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
    private final AssistantContextService contextService;
    private final CurrentUserService currentUserService;

    public AssistantController(
            AiAssistantService assistantService,
            AssistantContextService contextService,
            CurrentUserService currentUserService) {
        this.assistantService = assistantService;
        this.contextService = contextService;
        this.currentUserService = currentUserService;
    }

    @PostMapping("/chat")
    public AssistantChatResponse chat(
            @Valid @RequestBody AssistantChatRequest request,
            @AuthenticationPrincipal Object principal) {
        User owner = currentUserService.getAuthenticatedUser(principal);
        String context = contextService.buildContext(owner.getId(), request.portfolioId());
        return new AssistantChatResponse(
                assistantService.answer(request.message(), context, request.history(), request.locale()),
                Instant.now());
    }
}
