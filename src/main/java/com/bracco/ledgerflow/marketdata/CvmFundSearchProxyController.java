package com.bracco.ledgerflow.marketdata;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.server.ResponseStatusException;

/** Authenticated Core-to-Market-Data proxy for demand-driven CVM fund discovery. */
@RestController
@RequestMapping("/api/market-data/cvm/funds")
public class CvmFundSearchProxyController {

    private final RestClient client;
    private final String importToken;
    private final boolean configured;

    public CvmFundSearchProxyController(
            @Value("${app.market-data.base-url:}") String baseUrl,
            @Value("${app.market-data.import-token:}") String importToken) {
        var factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(10));
        factory.setReadTimeout(Duration.ofSeconds(30));
        this.client = baseUrl == null || baseUrl.isBlank() ? null
                : RestClient.builder().baseUrl(baseUrl.trim()).requestFactory(factory).build();
        this.importToken = importToken == null ? "" : importToken.trim();
        this.configured = client != null && !this.importToken.isBlank();
    }

    @GetMapping
    public List<Map<String, Object>> search(@RequestParam String q,
            @RequestParam(defaultValue = "30") int limit) {
        if (!configured) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "Market Data CVM catalogue search is not configured on the Core API.");
        }
        try {
            List<?> response = client.get()
                    .uri(uriBuilder -> uriBuilder.path("/api/catalog/cvm/funds")
                            .queryParam("q", q).queryParam("limit", Math.max(1, Math.min(limit, 50))).build())
                    .header("X-Market-Data-Import-Token", importToken)
                    .retrieve()
                    .body(List.class);
            if (response == null) return List.of();
            return response.stream().filter(Map.class::isInstance)
                    .map(item -> (Map<String, Object>) item).toList();
        } catch (RestClientResponseException exception) {
            throw new ResponseStatusException(exception.getStatusCode(),
                    exception.getResponseBodyAsString(), exception);
        } catch (ResourceAccessException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                    "Market Data service is temporarily unreachable.", exception);
        }
    }
}
