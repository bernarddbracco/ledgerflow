package com.bracco.ledgerflow.user;

import java.util.List;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClient;
import org.springframework.web.util.UriComponentsBuilder;

@Service
public class VerificationEmailService {

    private final RestClient brevoRestClient;
    private final String apiKey;
    private final String from;
    private final String fromName;
    private final String frontendUrl;

    public VerificationEmailService(
            RestClient brevoRestClient,
            @Value("${app.brevo.api-key}") String apiKey,
            @Value("${app.mail.from}") String from,
            @Value("${app.mail.from-name}") String fromName,
            @Value("${app.frontend.url}") String frontendUrl) {

        this.brevoRestClient = brevoRestClient;
        this.apiKey = apiKey;
        this.from = from;
        this.fromName = fromName;
        this.frontendUrl = frontendUrl;
    }

    public void sendVerificationEmail(String email, String token) {

        String verificationUrl = UriComponentsBuilder
                .fromUriString(frontendUrl)
                .path("/verify-email")
                .queryParam("token", token)
                .build()
                .encode()
                .toUriString();

        String text = """
                Olá!

                Recebemos uma solicitação de cadastro no LedgerFlow.

                Para confirmar seu endereço de e-mail, acesse o link:

                %s

                Este link é pessoal e possui prazo de validade.

                Se você não solicitou esse cadastro, ignore esta mensagem.

                LedgerFlow
                """.formatted(verificationUrl, verificationUrl, verificationUrl);

        String html = """
                <!DOCTYPE html>
                <html lang="pt-BR">
                  <body style="margin:0;padding:32px;background-color:#f1f5f9;font-family:Arial,sans-serif;color:#0f172a;">
                    <div style="max-width:560px;margin:0 auto;padding:32px;background:#ffffff;border-radius:16px;">
                      <h1 style="margin:0 0 16px;font-size:24px;">Confirme seu e-mail</h1>
                      <p style="font-size:15px;line-height:1.6;">Olá!</p>
                      <p style="font-size:15px;line-height:1.6;">Recebemos uma solicitação de cadastro no LedgerFlow. Para concluir seu cadastro, confirme seu endereço de e-mail clicando no botão abaixo.</p>
                      <p style="margin:28px 0;text-align:center;">
                        <a href="%s" style="display:inline-block;padding:14px 24px;border-radius:10px;background:#2563eb;color:#ffffff;text-decoration:none;font-weight:bold;">Confirmar meu e-mail</a>
                      </p>
                      <p style="font-size:13px;line-height:1.6;color:#475569;">Se o botão não funcionar, use este link para confirmar seu e-mail:</p>
                      <p style="font-size:13px;line-height:1.6;word-break:break-all;"><a href="%s" style="color:#2563eb;">%s</a></p>
                      <p style="font-size:13px;line-height:1.6;color:#475569;">Este link é pessoal e expira em 24 horas. Se você não solicitou esse cadastro, ignore esta mensagem.</p>
                      <p style="margin-top:28px;font-size:14px;color:#64748b;">LedgerFlow</p>
                    </div>
                  </body>
                </html>
                """.formatted(verificationUrl);

        BrevoEmailPayload payload = new BrevoEmailPayload(
                new BrevoSender(fromName, from),
                List.of(new BrevoRecipient(email)),
                "Confirme seu e-mail - LedgerFlow",
                text,
                html
        );

        try {
            brevoRestClient.post()
                    .uri("/v3/smtp/email")
                    .header("api-key", apiKey)
                    .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                    .body(payload)
                    .retrieve()
                    .onStatus(
                            status -> status.isError(),
                            (request, response) -> {
                                throw new EmailDeliveryException(
                                        "Brevo email API returned HTTP "
                                                + response.getStatusCode().value()
                                );
                            }
                    )
                    .toBodilessEntity();
        } catch (EmailDeliveryException exception) {
            throw exception;
        } catch (RestClientException ignored) {
            throw new EmailDeliveryException(
                    "Unable to reach the Brevo email API"
            );
        }
    }

    private record BrevoSender(String name, String email) {
    }

    private record BrevoRecipient(String email) {
    }

    private record BrevoEmailPayload(
            BrevoSender sender,
            List<BrevoRecipient> to,
            String subject,
            String textContent,
            String htmlContent) {
    }
}
