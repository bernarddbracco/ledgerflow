package com.bracco.ledgerflow.smartimport;

import com.google.auth.oauth2.AccessToken;
import com.google.auth.oauth2.GoogleCredentials;
import java.io.IOException;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.client.ResourceAccessException;

/**
 * Server-side client for the private Cloud Run Smart Import extraction service.
 * Uses Render managed OIDC / Google Workload Identity Federation through ADC;
 * no service-account key or browser-visible secret is required.
 */
@Component
public class SmartImportClient {

    private static final String CLOUD_PLATFORM_SCOPE =
            "https://www.googleapis.com/auth/cloud-platform";
    private static final long ID_TOKEN_CACHE_SECONDS = 45 * 60;

    private final String serviceUrl;
    private final String serviceAccountEmail;
    private final String serviceToken;
    private final RestClient smartImportClient;
    private final RestClient iamClient = RestClient.create();

    private volatile CachedIdToken cachedIdToken;

    public SmartImportClient(
            @Value("${app.smart-import.base-url:}") String serviceUrl,
            @Value("${app.smart-import.invoker-service-account:}") String serviceAccountEmail,
            @Value("${app.smart-import.service-token:}") String serviceToken) {
        this.serviceUrl = serviceUrl == null ? "" : serviceUrl.trim().replaceAll("/+$", "");
        this.serviceAccountEmail = serviceAccountEmail == null ? "" : serviceAccountEmail.trim();
        this.serviceToken = serviceToken == null ? "" : serviceToken.trim();
        var requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(Duration.ofSeconds(10));
        requestFactory.setReadTimeout(Duration.ofSeconds(300));
        this.smartImportClient = this.serviceUrl.isBlank() ? null
                : RestClient.builder().baseUrl(this.serviceUrl).requestFactory(requestFactory).build();
    }

    public boolean isConfigured() {
        return smartImportClient != null && !serviceAccountEmail.isBlank() && !serviceToken.isBlank();
    }

    public Object analyze(Resource file, String filename, MediaType contentType) {
        if (!isConfigured()) {
            throw new IllegalStateException("Smart Import is not configured on the Core API.");
        }

        MultiValueMap<String, Object> parts = new LinkedMultiValueMap<>();
        HttpHeaders fileHeaders = new HttpHeaders();
        fileHeaders.setContentType(contentType);
        String safeFilename = filename == null ? "document" : filename.replace("\\", "/");
        safeFilename = safeFilename.substring(safeFilename.lastIndexOf("/") + 1).replaceAll("[\\r\\n\\\"]", "_");
        if (safeFilename.isBlank()) safeFilename = "document";
        fileHeaders.setContentDispositionFormData("file", safeFilename);
        parts.add("file", new HttpEntity<>(file, fileHeaders));

        try {
            return smartImportClient.post()
                    .uri("/api/v1/imports/analyze")
                    .header("Authorization", "Bearer " + getIdToken())
                    .header("X-Smart-Import-Token", serviceToken)
                    .contentType(MediaType.MULTIPART_FORM_DATA)
                    .body(parts)
                    .retrieve()
                    .body(Object.class);
        } catch (RestClientResponseException | ResourceAccessException exception) {
            throw exception;
        }
    }

    private String getIdToken() {
        CachedIdToken current = cachedIdToken;
        if (current != null && current.expiresAt().isAfter(Instant.now())) {
            return current.value();
        }

        synchronized (this) {
            current = cachedIdToken;
            if (current != null && current.expiresAt().isAfter(Instant.now())) {
                return current.value();
            }

            try {
                GoogleCredentials credentials = GoogleCredentials.getApplicationDefault()
                        .createScoped(List.of(CLOUD_PLATFORM_SCOPE));
                credentials.refreshIfExpired();
                AccessToken accessToken = credentials.getAccessToken();
                if (accessToken == null) {
                    credentials.refresh();
                    accessToken = credentials.getAccessToken();
                }
                if (accessToken == null) {
                    throw new IllegalStateException("Google Cloud workload identity did not provide an access token.");
                }

                Map<?, ?> response = iamClient.post()
                        .uri("https://iamcredentials.googleapis.com/v1/projects/-/serviceAccounts/{serviceAccount}:generateIdToken",
                                serviceAccountEmail)
                        .header("Authorization", "Bearer " + accessToken.getTokenValue())
                        .contentType(MediaType.APPLICATION_JSON)
                        .body(Map.of("audience", serviceUrl, "includeEmail", true))
                        .retrieve()
                        .body(Map.class);

                Object token = response == null ? null : response.get("token");
                if (!(token instanceof String value) || value.isBlank()) {
                    throw new IllegalStateException("Google IAM did not return a Cloud Run identity token.");
                }

                cachedIdToken = new CachedIdToken(value, Instant.now().plusSeconds(ID_TOKEN_CACHE_SECONDS));
                return value;
            } catch (IOException exception) {
                throw new IllegalStateException("Unable to obtain Google Cloud workload identity credentials.", exception);
            }
        }
    }

    private record CachedIdToken(String value, Instant expiresAt) {}
}
