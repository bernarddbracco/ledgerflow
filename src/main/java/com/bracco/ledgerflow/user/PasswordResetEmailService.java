package com.bracco.ledgerflow.user;

import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.util.UriComponentsBuilder;

@Service
public class PasswordResetEmailService {
    private final RestClient client;
    private final String apiKey, from, fromName, frontendUrl;

    public PasswordResetEmailService(
            RestClient brevoRestClient,
            @Value("${app.brevo.api-key}") String apiKey,
            @Value("${app.mail.from}") String from,
            @Value("${app.mail.from-name}") String fromName,
            @Value("${app.frontend.url}") String frontendUrl) {
        this.client = brevoRestClient;
        this.apiKey = apiKey;
        this.from = from;
        this.fromName = fromName;
        this.frontendUrl = frontendUrl;
    }

    public void send(String email, String token) {
        String url = UriComponentsBuilder.fromUriString(frontendUrl)
                .path("/reset-password").queryParam("token", token).build().encode().toUriString();
        String text = """
                Olá!

                Recebemos uma solicitação para redefinir a senha da sua conta LedgerFlow.
                Use o link abaixo para criar uma nova senha:

                %s

                Este link expira em 30 minutos e pode ser usado uma única vez.
                Se você não solicitou a redefinição, ignore esta mensagem.

                LedgerFlow
                """.formatted(url);
        String html = """
                <!DOCTYPE html><html lang="pt-BR"><body style="font-family:Arial,sans-serif;color:#0f172a;padding:32px">
                <div style="max-width:560px;margin:auto;padding:28px;border:1px solid #e2e8f0;border-radius:14px">
                <h1>Redefinição de senha</h1>
                <p>Recebemos uma solicitação para redefinir a senha da sua conta LedgerFlow.</p>
                <p style="text-align:center;margin:28px"><a href="%s" style="display:inline-block;padding:14px 24px;background:#2563eb;color:#fff;text-decoration:none;border-radius:9px;font-weight:bold">Criar nova senha</a></p>
                <p>Se o botão não funcionar, copie ou abra este link:</p>
                <p style="word-break:break-all"><a href="%s">%s</a></p>
                <p>O link expira em 30 minutos e só pode ser usado uma vez. Se não foi você, ignore esta mensagem.</p>
                <p>LedgerFlow</p></div></body></html>
                """.formatted(url, url, url);
        var payload = new Payload(new Sender(fromName, from), List.of(new Recipient(email)),
                "Redefina sua senha - LedgerFlow", text, html);
        try {
            client.post().uri("/v3/smtp/email").header("api-key", apiKey)
                    .contentType(MediaType.APPLICATION_JSON).body(payload).retrieve()
                    .onStatus(status -> status.isError(), (request, response) -> {
                        throw new EmailDeliveryException("Brevo email API returned HTTP " + response.getStatusCode().value());
                    }).toBodilessEntity();
        } catch (EmailDeliveryException e) {
            throw e;
        } catch (RestClientException e) {
            throw new EmailDeliveryException("Unable to reach the Brevo email API");
        }
    }

    private record Sender(String name, String email) {}
    private record Recipient(String email) {}
    private record Payload(Sender sender, List<Recipient> to, String subject, String textContent, String htmlContent) {}
}
