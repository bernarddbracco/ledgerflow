package com.bracco.ledgerflow.assistant;

import com.bracco.ledgerflow.user.EmailDeliveryException;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.util.HtmlUtils;

@Service
public class SupportEmailService {

    private final RestClient client;
    private final String apiKey;
    private final String mailFrom;
    private final String fromName;

    public SupportEmailService(
            RestClient brevoRestClient,
            @Value("${app.brevo.api-key}") String apiKey,
            @Value("${app.mail.from}") String mailFrom,
            @Value("${app.mail.from-name}") String fromName) {
        this.client = brevoRestClient;
        this.apiKey = apiKey;
        this.mailFrom = mailFrom;
        this.fromName = fromName;
    }

    public void send(
            String category,
            String subject,
            String body,
            String userName,
            String userEmail) {
        String safeSubject = subject.replaceAll("[\\r\\n]+", " ").trim();
        String emailSubject = "[LedgerFlow Support] " + safeSubject;
        String text = """
                Nova mensagem recebida pela seção de Suporte do LedgerFlow.

                Categoria: %s
                Usuário: %s
                E-mail para retorno: %s

                Assunto informado:
                %s

                Mensagem:
                %s
                """.formatted(categoryLabel(category), valueOrFallback(userName, "Não informado"),
                valueOrFallback(userEmail, "Não informado"), safeSubject, body.trim());

        String html = """
                <!DOCTYPE html><html lang="pt-BR"><body style="font-family:Arial,sans-serif;color:#0f172a;padding:28px">
                <div style="max-width:680px;margin:auto;padding:24px;border:1px solid #e2e8f0;border-radius:14px">
                <h2>Nova mensagem de suporte — LedgerFlow</h2>
                <p><strong>Categoria:</strong> %s</p>
                <p><strong>Usuário:</strong> %s</p>
                <p><strong>E-mail para retorno:</strong> %s</p>
                <p><strong>Assunto:</strong> %s</p>
                <hr style="border:0;border-top:1px solid #e2e8f0;margin:20px 0">
                <div style="white-space:pre-wrap;line-height:1.6">%s</div>
                </div></body></html>
                """.formatted(
                HtmlUtils.htmlEscape(categoryLabel(category)),
                HtmlUtils.htmlEscape(valueOrFallback(userName, "Não informado")),
                HtmlUtils.htmlEscape(valueOrFallback(userEmail, "Não informado")),
                HtmlUtils.htmlEscape(safeSubject),
                HtmlUtils.htmlEscape(body.trim()));

        ReplyTo replyTo = userEmail == null || userEmail.isBlank()
                ? null : new ReplyTo(userEmail, valueOrFallback(userName, userEmail));
        Payload payload = new Payload(
                new Sender(fromName, mailFrom),
                List.of(new Recipient(mailFrom)),
                replyTo,
                emailSubject,
                text,
                html);

        try {
            client.post().uri("/v3/smtp/email")
                    .header("api-key", apiKey)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(payload)
                    .retrieve()
                    .onStatus(status -> status.isError(), (request, response) -> {
                        throw new EmailDeliveryException(
                                "Brevo email API returned HTTP " + response.getStatusCode().value());
                    })
                    .toBodilessEntity();
        } catch (EmailDeliveryException exception) {
            throw exception;
        } catch (RestClientException exception) {
            throw new EmailDeliveryException("Unable to reach the Brevo email API");
        }
    }

    private String categoryLabel(String category) {
        return switch (category) {
            case "BUG_REPORT" -> "Relato de erro";
            case "FEATURE_REQUEST" -> "Sugestão de melhoria";
            default -> "Dúvida não resolvida";
        };
    }

    private String valueOrFallback(String value, String fallback) {
        return value == null || value.isBlank() ? fallback : value.trim();
    }

    private record Sender(String name, String email) {}
    private record Recipient(String email) {}
    private record ReplyTo(String email, String name) {}
    private record Payload(
            Sender sender,
            List<Recipient> to,
            ReplyTo replyTo,
            String subject,
            String textContent,
            String htmlContent) {}
}