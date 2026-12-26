package com.bracco.ledgerflow.user;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

class VerificationEmailServiceTest {

    private MockRestServiceServer server;
    private VerificationEmailService service;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder()
                .baseUrl("https://api.brevo.com");
        server = MockRestServiceServer.bindTo(builder).build();

        service = new VerificationEmailService(
                builder.build(),
                "test-api-key",
                "sender@example.com",
                "LedgerFlow",
                "https://ledgerflow.bracco42.workers.dev"
        );
    }

    @Test
    void sendsVerificationEmailWithExpectedHeadersAndPayload() {
        server.expect(requestTo("https://api.brevo.com/v3/smtp/email"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("api-key", "test-api-key"))
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(org.springframework.test.web.client.match.MockRestRequestMatchers
                        .jsonPath("$.sender.name").value("LedgerFlow"))
                .andExpect(org.springframework.test.web.client.match.MockRestRequestMatchers
                        .jsonPath("$.sender.email").value("sender@example.com"))
                .andExpect(org.springframework.test.web.client.match.MockRestRequestMatchers
                        .jsonPath("$.to[0].email").value("recipient@example.com"))
                .andExpect(org.springframework.test.web.client.match.MockRestRequestMatchers
                        .jsonPath("$.subject").value("Confirme seu e-mail - LedgerFlow"))
                .andExpect(org.springframework.test.web.client.match.MockRestRequestMatchers
                        .jsonPath("$.textContent", containsString(
                                "https://ledgerflow.bracco42.workers.dev/verify-email?token=test-token")))
                .andExpect(org.springframework.test.web.client.match.MockRestRequestMatchers
                        .jsonPath("$.htmlContent", containsString(
                                "<a href=\"https://ledgerflow.bracco42.workers.dev/verify-email?token=test-token\"")))
                .andExpect(org.springframework.test.web.client.match.MockRestRequestMatchers
                        .jsonPath("$.htmlContent", containsString("Confirmar meu e-mail")))
                .andExpect(org.springframework.test.web.client.match.MockRestRequestMatchers
                        .jsonPath("$.htmlContent", containsString(
                                ">https://ledgerflow.bracco42.workers.dev/verify-email?token=test-token</a>")))
                .andRespond(withSuccess("{}", MediaType.APPLICATION_JSON));

        service.sendVerificationEmail("recipient@example.com", "test-token");

        server.verify();
    }

    @Test
    void treatsBrevoHttpFailureAsSanitizedEmailDeliveryFailure() {
        server.expect(requestTo("https://api.brevo.com/v3/smtp/email"))
                .andRespond(withStatus(HttpStatus.BAD_REQUEST)
                        .body("{\"message\":\"test-api-key and sensitive token\"}")
                        .contentType(MediaType.APPLICATION_JSON));

        assertThatThrownBy(() ->
                service.sendVerificationEmail("recipient@example.com", "test-token"))
                .isInstanceOf(EmailDeliveryException.class)
                .satisfies(exception -> assertThat(exception.getMessage())
                        .isEqualTo("Brevo email API returned HTTP 400")
                        .doesNotContain("test-api-key", "test-token"));

        server.verify();
    }
}
