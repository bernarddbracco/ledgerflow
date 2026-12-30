package com.bracco.ledgerflow.user;

import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

class PasswordResetEmailServiceTest {
    private MockRestServiceServer server;
    private PasswordResetEmailService service;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder().baseUrl("https://api.brevo.com");
        server = MockRestServiceServer.bindTo(builder).build();
        service = new PasswordResetEmailService(builder.build(), "test-key",
                "sender@example.com", "LedgerFlow",
                "https://ledgerflow.bracco42.workers.dev");
    }

    @Test
    void sendsTextAndClickableHtmlResetLink() {
        String expectedUrl = "https://ledgerflow.bracco42.workers.dev/reset-password?token=opaque-token";
        server.expect(requestTo("https://api.brevo.com/v3/smtp/email"))
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.subject").value("Redefina sua senha - LedgerFlow"))
                .andExpect(jsonPath("$.textContent", containsString(expectedUrl)))
                .andExpect(jsonPath("$.htmlContent", containsString("href=\"" + expectedUrl + "\"")))
                .andExpect(jsonPath("$.htmlContent", containsString(">" + expectedUrl + "</a>")))
                .andRespond(withSuccess("{}", MediaType.APPLICATION_JSON));

        service.send("recipient@example.com", "opaque-token");
        server.verify();
    }
}
