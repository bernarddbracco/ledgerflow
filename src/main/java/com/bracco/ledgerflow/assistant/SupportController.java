package com.bracco.ledgerflow.assistant;

import com.bracco.ledgerflow.assistant.dto.SupportChatRequest;
import com.bracco.ledgerflow.assistant.dto.SupportDraftRequest;
import com.bracco.ledgerflow.assistant.dto.SupportEmailDraftResponse;
import com.bracco.ledgerflow.assistant.dto.SupportEmailRequest;
import com.bracco.ledgerflow.assistant.dto.SupportEmailResponse;
import com.bracco.ledgerflow.user.CurrentUserService;
import com.bracco.ledgerflow.user.LedgerFlowUserDetails;
import com.bracco.ledgerflow.user.User;
import jakarta.validation.Valid;
import java.time.Instant;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/support")
public class SupportController {

    private static final String SUPPORT_CONTEXT = """
            LEDGERFLOW PRODUCT SUPPORT MODE.
            Answer questions about using the LedgerFlow application, its screens, workflows,
            terminology, and general troubleshooting. Be clear, practical, and honest.
            Do not invent features, settings, support policies, or product behavior.
            If you cannot confidently resolve the issue, say so and recommend contacting the
            support team by email. For bug reports, ask for the screen, action, expected result,
            actual result, and non-sensitive error text when useful.
            Never request passwords, authentication tokens, CPF, account numbers, statements,
            or other personal, banking, financial, or sensitive information.
            This support conversation has no portfolio context. Do not ask the user to select
            a portfolio and do not infer or analyze personal financial holdings.
            """;

    private static final Pattern EMAIL_DRAFT_PATTERN = Pattern.compile(
            "(?is)^\\s*SUBJECT\\s*:\\s*(.*?)\\s*BODY\\s*:\\s*(.*?)\\s*$");

    private final AiAssistantService assistantService;
    private final SupportEmailService supportEmailService;
    private final CurrentUserService currentUserService;

    public SupportController(
            AiAssistantService assistantService,
            SupportEmailService supportEmailService,
            CurrentUserService currentUserService) {
        this.assistantService = assistantService;
        this.supportEmailService = supportEmailService;
        this.currentUserService = currentUserService;
    }

    @PostMapping("/chat")
    public com.bracco.ledgerflow.assistant.dto.AssistantChatResponse chat(
            @Valid @RequestBody SupportChatRequest request) {
        String answer = assistantService.answer(
                request.message(),
                SUPPORT_CONTEXT,
                request.history(),
                request.locale());
        return new com.bracco.ledgerflow.assistant.dto.AssistantChatResponse(answer, Instant.now());
    }

    @PostMapping("/draft-email")
    public SupportEmailDraftResponse draftEmail(@Valid @RequestBody SupportDraftRequest request) {
        String prompt = """
                Prepare a concise, professional support email based only on the conversation below.
                Contact reason: %s.
                Preserve the user's actual issue or suggestion. Do not invent reproduction steps,
                dates, promises, impact, or facts. Do not include sensitive personal, banking,
                financial data, passwords, CPF, account numbers, or credentials. Refer to such
                details generically if they appear in the conversation.
                Return exactly this format, without markdown fences or additional commentary:
                SUBJECT: a concise email subject
                BODY:
                greeting, clear summary, relevant context and a polite closing

                Conversation:
                %s
                """.formatted(categoryLabel(request.category()), request.conversation());

        String generated = assistantService.answer(prompt, SUPPORT_CONTEXT, List.of(), request.locale());
        Matcher matcher = EMAIL_DRAFT_PATTERN.matcher(generated);
        if (matcher.matches() && !matcher.group(1).isBlank() && !matcher.group(2).isBlank()) {
            return new SupportEmailDraftResponse(
                    matcher.group(1).trim().replaceAll("[\\r\\n]+", " "),
                    matcher.group(2).trim());
        }
        return new SupportEmailDraftResponse(
                "Solicitação de suporte - LedgerFlow",
                generated.trim());
    }

    @PostMapping("/email")
    public SupportEmailResponse sendEmail(
            @Valid @RequestBody SupportEmailRequest request,
            @AuthenticationPrincipal Object principal) {
        User user = currentUserService.getAuthenticatedUser(principal);
        String email = principal instanceof LedgerFlowUserDetails localUser
                ? localUser.getUsername()
                : principal instanceof OidcUser googleUser ? googleUser.getEmail() : null;

        supportEmailService.send(
                request.category(),
                request.subject(),
                request.body(),
                user.getName(),
                email);
        return new SupportEmailResponse("E-mail enviado ao suporte.", Instant.now());
    }

    private String categoryLabel(String category) {
        return switch (category) {
            case "BUG_REPORT" -> "Bug report";
            case "FEATURE_REQUEST" -> "Feature suggestion";
            default -> "Unresolved question";
        };
    }
}