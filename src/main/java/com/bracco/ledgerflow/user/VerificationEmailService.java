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
                """.formatted(verificationUrl);

        BrevoEmailPayload payload = new BrevoEmailPayload(
                new BrevoSender(fromName, from),
                List.of(new BrevoRecipient(email)),
                "Confirme seu e-mail - LedgerFlow",
                text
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
            String textContent) {
    }
}
