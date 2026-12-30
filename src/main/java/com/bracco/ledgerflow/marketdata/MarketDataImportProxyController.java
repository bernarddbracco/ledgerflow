package com.bracco.ledgerflow.marketdata;

import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/market-data/imports")
public class MarketDataImportProxyController {

    private static final String TOKEN_HEADER = "X-Market-Data-Import-Token";

    private final RestClient restClient;
    private final String importToken;
    private final boolean configured;

    public MarketDataImportProxyController(
            @Value("${app.market-data.base-url:}") String baseUrl,
            @Value("${app.market-data.import-token:}") String importToken) {
        this.restClient = baseUrl == null || baseUrl.isBlank()
                ? null : RestClient.create(baseUrl.trim());
        this.importToken = importToken == null ? "" : importToken.trim();
        this.configured = this.restClient != null && !this.importToken.isBlank();
    }

    @GetMapping("/runs")
    public ResponseEntity<?> recentRuns(@RequestParam(defaultValue = "25") int limit) {
        if (!configured) return notConfigured();
        int safeLimit = Math.max(1, Math.min(limit, 100));
        try {
            Object response = restClient.get()
                    .uri("/api/imports/runs?limit={limit}", safeLimit)
                    .header(TOKEN_HEADER, importToken)
                    .retrieve()
                    .body(Object.class);
            return ResponseEntity.ok(response);
        } catch (RestClientResponseException exception) {
            return upstreamError(exception);
        } catch (ResourceAccessException exception) {
            return unavailable();
        }
    }

    @PostMapping("/b3-cotahist/upload-session")
    public ResponseEntity<?> createCotahistUploadSession(
            @RequestParam("fileName") String fileName,
            @RequestParam("sizeBytes") long sizeBytes) {
        if (!configured) return notConfigured();
        try {
            Object response = restClient.post()
                    .uri(uriBuilder -> uriBuilder.path("/api/imports/b3-cotahist/upload-session")
                            .queryParam("fileName", fileName)
                            .queryParam("sizeBytes", sizeBytes)
                            .build())
                    .header(TOKEN_HEADER, importToken)
                    .retrieve()
                    .body(Object.class);
            return ResponseEntity.accepted().body(response);
        } catch (RestClientResponseException exception) {
            return upstreamError(exception);
        } catch (ResourceAccessException exception) {
            return unavailable();
        }
    }

    @PostMapping("/b3-cotahist/{runId}/complete")
    public ResponseEntity<?> completeCotahistUpload(@PathVariable java.util.UUID runId) {
        if (!configured) return notConfigured();
        try {
            Object response = restClient.post()
                    .uri("/api/imports/b3-cotahist/{runId}/complete", runId)
                    .header(TOKEN_HEADER, importToken)
                    .retrieve()
                    .body(Object.class);
            return ResponseEntity.accepted().body(response);
        } catch (RestClientResponseException exception) {
            return upstreamError(exception);
        } catch (ResourceAccessException exception) {
            return unavailable();
        }
    }

    @PostMapping("/b3-cotahist/start")
    public ResponseEntity<?> startCotahist(@RequestParam("fileName") String fileName) {
        if (!configured) return notConfigured();
        try {
            Object response = restClient.post()
                    .uri(uriBuilder -> uriBuilder.path("/api/imports/b3-cotahist/start")
                            .queryParam("fileName", fileName).build())
                    .header(TOKEN_HEADER, importToken)
                    .retrieve()
                    .body(Object.class);
            return ResponseEntity.accepted().body(response);
        } catch (RestClientResponseException exception) {
            return upstreamError(exception);
        } catch (ResourceAccessException exception) {
            return unavailable();
        }
    }

    @PostMapping(value = "/b3-cotahist/{runId}", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<?> uploadCotahist(
            @PathVariable java.util.UUID runId,
            @RequestParam(required = false) MultipartFile file) {
        if (!configured) return notConfigured();
        if (file == null || file.isEmpty()) {
            return ResponseEntity.badRequest().body(Map.of("message", "Select an authorized COTAHIST TXT or ZIP file."));
        }
        try {
            MultiValueMap<String, Object> parts = new LinkedMultiValueMap<>();
            parts.add("file", file.getResource());
            Object response = restClient.post()
                    .uri("/api/imports/b3-cotahist/{runId}", runId)
                    .header(TOKEN_HEADER, importToken)
                    .contentType(MediaType.MULTIPART_FORM_DATA)
                    .body(parts)
                    .retrieve()
                    .body(Object.class);
            return ResponseEntity.ok(response);
        } catch (RestClientResponseException exception) {
            return upstreamError(exception);
        } catch (ResourceAccessException exception) {
            return unavailable();
        }
    }

    @PostMapping(value = "/{provider}", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<?> importData(
            @PathVariable String provider,
            @RequestParam(defaultValue = "90") int lookbackDays,
            @RequestParam(required = false) MultipartFile file) {
        if (!configured) return notConfigured();

        String path = switch (provider) {
            case "tesouro-direto" -> "/api/imports/tesouro-direto";
            case "cvm" -> "/api/imports/cvm";
            case "bcb-sgs" -> "/api/imports/bcb-sgs?lookbackDays=" + Math.max(1, Math.min(lookbackDays, 3650));
            case "bcb-sgs-history" -> "/api/imports/bcb-sgs/history";
            case "bls-cpi" -> "/api/imports/bls-cpi";
            case "b3-cotahist" -> "/api/imports/b3-cotahist";
            default -> null;
        };
        if (path == null) {
            return ResponseEntity.badRequest().body(Map.of("message", "Unsupported Market Data import provider."));
        }

        try {
            RestClient.RequestBodySpec request = restClient.post()
                    .uri(path)
                    .header(TOKEN_HEADER, importToken);

            if ("b3-cotahist".equals(provider)) {
                if (file == null || file.isEmpty()) {
                    return ResponseEntity.badRequest().body(Map.of("message", "Select an authorized COTAHIST TXT or ZIP file."));
                }
                MultiValueMap<String, Object> parts = new LinkedMultiValueMap<>();
                parts.add("file", file.getResource());
                request.contentType(MediaType.MULTIPART_FORM_DATA);
                return ResponseEntity.ok(request.body(parts).retrieve().body(Object.class));
            }

            return ResponseEntity.ok(request.retrieve().body(Object.class));
        } catch (RestClientResponseException exception) {
            return upstreamError(exception);
        } catch (ResourceAccessException exception) {
            return unavailable();
        }
    }

    private ResponseEntity<?> notConfigured() {
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                .body(Map.of("message", "Market Data import proxy is not configured on the Core API."));
    }

    private ResponseEntity<?> unavailable() {
        return ResponseEntity.status(HttpStatus.BAD_GATEWAY)
                .body(Map.of("message", "Market Data service is temporarily unreachable."));
    }

    private ResponseEntity<?> upstreamError(RestClientResponseException exception) {
        String body = exception.getResponseBodyAsString();
        return ResponseEntity.status(exception.getStatusCode())
                .body(Map.of("message", body == null || body.isBlank()
                        ? "Market Data service rejected the request." : body));
    }
}
