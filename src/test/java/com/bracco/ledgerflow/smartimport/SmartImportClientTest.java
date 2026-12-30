package com.bracco.ledgerflow.smartimport;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class SmartImportClientTest {

    @Test
    void isNotConfiguredWhenAnyRequiredConnectionSettingIsMissing() {
        assertThat(new SmartImportClient("", "", "").isConfigured()).isFalse();
        assertThat(new SmartImportClient("https://service.run.app", "", "token").isConfigured()).isFalse();
        assertThat(new SmartImportClient("https://service.run.app", "invoker@example.iam.gserviceaccount.com", "").isConfigured())
                .isFalse();
    }

    @Test
    void isConfiguredOnlyWhenPrivateEndpointAndServerCredentialsArePresent() {
        SmartImportClient client = new SmartImportClient(
                "https://service.run.app/",
                "invoker@example.iam.gserviceaccount.com",
                "server-only-token");

        assertThat(client.isConfigured()).isTrue();
    }
}
