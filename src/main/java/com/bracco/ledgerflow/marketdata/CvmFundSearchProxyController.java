package com.bracco.ledgerflow.marketdata;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.math.BigDecimal;
import com.bracco.ledgerflow.instrument.CvmInstrumentIdentityService;
import com.bracco.ledgerflow.instrument.dto.InstrumentResponse;
import com.bracco.ledgerflow.outbox.UnmatchedMarketPriceEventReplayCoordinator;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.transaction.annotation.Transactional;

/** Authenticated Core-to-Market-Data proxy for demand-driven CVM fund discovery. */
@RestController
@RequestMapping("/api/market-data/cvm/funds")
public class CvmFundSearchProxyController {

    private final RestClient client;
    private final String importToken;
    private final boolean configured;
    private final CvmInstrumentIdentityService cvmInstruments;
    private final JdbcTemplate jdbc;
    private final UnmatchedMarketPriceEventReplayCoordinator unmatchedPriceReplay;

    public CvmFundSearchProxyController(
            @Value("${app.market-data.base-url:}") String baseUrl,
            @Value("${app.market-data.import-token:}") String importToken,
            CvmInstrumentIdentityService cvmInstruments, JdbcTemplate jdbc,
            UnmatchedMarketPriceEventReplayCoordinator unmatchedPriceReplay) {
        var factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(10));
        factory.setReadTimeout(Duration.ofSeconds(30));
        this.client = baseUrl == null || baseUrl.isBlank() ? null
                : RestClient.builder().baseUrl(baseUrl.trim()).requestFactory(factory).build();
        this.importToken = importToken == null ? "" : importToken.trim();
        this.configured = client != null && !this.importToken.isBlank();
        this.cvmInstruments = cvmInstruments;
        this.jdbc = jdbc;
        this.unmatchedPriceReplay = unmatchedPriceReplay;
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
    @PostMapping("/onboard")
    public InstrumentResponse onboard(@RequestBody CvmFundOnboardingRequest request) {
        if (!configured) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "Market Data CVM catalogue search is not configured on the Core API.");
        }
        String cnpj = request.cnpj() == null ? "" : request.cnpj().replaceAll("\\D", "");
        if (!cnpj.matches("[0-9]{14}") || request.entityType() == null || request.entityId() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Select a CVM fund, class or subclass with a valid CNPJ.");
        }
        try {
            List<?> response = client.get()
                    .uri(uriBuilder -> uriBuilder.path("/api/catalog/cvm/funds")
                            .queryParam("q", cnpj).queryParam("limit", 50).build())
                    .header("X-Market-Data-Import-Token", importToken)
                    .retrieve().body(List.class);
            Map<?, ?> selected = response == null ? null : response.stream()
                    .filter(Map.class::isInstance).map(item -> (Map<?, ?>) item)
                    .filter(item -> cnpj.equals(Objects.toString(item.get("cnpj"), "")))
                    .filter(item -> request.entityType().equals(Objects.toString(item.get("entityType"), "")))
                    .filter(item -> request.entityId().equals(Objects.toString(item.get("entityId"), "")))
                    .findFirst().orElse(null);
            if (selected == null) {
                throw new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "The selected CVM record was not found in the official catalogue. Search again.");
            }
            String status = Objects.toString(selected.get("status"), "");
            if (!"Em Funcionamento Normal".equalsIgnoreCase(status)) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "Only active CVM records can be added to the Core catalogue.");
            }
            String name = Objects.toString(selected.get("name"), "");
            String parentId = Objects.toString(selected.get("parentId"), "");
            String parentFundId = Objects.toString(selected.get("parentFundId"), "");
            var instrument = cvmInstruments.onboard(request.entityType(), request.entityId(),
                    parentId.isBlank() ? null : parentId,
                    parentFundId.isBlank() ? null : parentFundId, cnpj, name);
            unmatchedPriceReplay.replayForIdentifiers(java.util.Arrays.asList(
                    cnpj, "CVM-" + cnpj, instrument.getCode(), instrument.getIsin(),
                    request.entityId()));
            return InstrumentResponse.from(instrument);
        } catch (RestClientResponseException exception) {
            throw new ResponseStatusException(exception.getStatusCode(),
                    exception.getResponseBodyAsString(), exception);
        } catch (ResourceAccessException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                    "Market Data service is temporarily unreachable.", exception);
        }
    }


    @PostMapping("/{instrumentId}/import-rules")
    @Transactional
    public Map<String, Object> importFundRules(@org.springframework.web.bind.annotation.PathVariable UUID instrumentId) {
        if (!configured) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "Market Data CVM rules import is not configured on the Core API.");
        }
        List<String> cnpjs = jdbc.query(
                "SELECT cvm_cnpj FROM investment_instruments WHERE id = ? "
                        + "AND asset_class IN ('INVESTMENT_FUND', 'ETF', 'REAL_ESTATE_FUND')",
                (rs, rowNum) -> rs.getString("cvm_cnpj"), instrumentId);
        if (cnpjs.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Fund instrument not found.");
        }
        String cnpj = Objects.toString(cnpjs.getFirst(), "").replaceAll("\\D", "");
        if (!cnpj.matches("[0-9]{14}")) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "This fund has no official CVM CNPJ. Search the CVM catalogue by name and add the matching record first.");
        }
        try {
            List<?> response = client.get()
                    .uri(uriBuilder -> uriBuilder.path("/api/catalog/cvm/funds/rules")
                            .queryParam("cnpj", cnpj).build())
                    .header("X-Market-Data-Import-Token", importToken)
                    .retrieve().body(List.class);
            int imported = 0;
            int alreadyPresent = 0;
            if (response != null) {
                for (Object item : response) {
                    if (!(item instanceof Map<?, ?> rule)) continue;
                    String ruleCode = Objects.toString(rule.get("ruleCode"), "");
                    String sourceUrl = Objects.toString(rule.get("sourceDocumentUrl"), "");
                    String sourceHash = Objects.toString(rule.get("sourceDocumentSha256"), "");
                    if (ruleCode.isBlank() || sourceUrl.isBlank() || sourceHash.isBlank()) continue;
                    Boolean exists = jdbc.queryForObject("""
                            SELECT EXISTS (
                                SELECT 1 FROM fund_rules
                                 WHERE instrument_id = ? AND rule_code = ? AND source_type = 'CVM_LAMINA'
                                   AND source_document_url = ? AND source_document_sha256 = ?
                            )
                            """, Boolean.class, instrumentId, ruleCode, sourceUrl, sourceHash);
                    if (Boolean.TRUE.equals(exists)) {
                        alreadyPresent++;
                        continue;
                    }
                    Object rawNumeric = rule.get("valueNumeric");
                    BigDecimal numeric = rawNumeric instanceof Number number
                            ? new BigDecimal(number.toString()) : null;
                    String valueText = rule.get("valueText") == null
                            ? null : Objects.toString(rule.get("valueText"), null);
                    Object rawPage = rule.get("sourcePage");
                    Integer page = rawPage instanceof Number number ? number.intValue() : null;
                    Object rawConfidence = rule.get("confidence");
                    BigDecimal confidence = rawConfidence instanceof Number number
                            ? new BigDecimal(number.toString()) : null;
                    int inserted = jdbc.update("""
                            INSERT INTO fund_rules
                            (id, instrument_id, rule_code, value_numeric, value_text, unit,
                             effective_from, effective_to, is_essential, source_type,
                             source_document_url, source_document_sha256, source_page,
                             evidence_text, extraction_method, confidence, review_status)
                            VALUES (?, ?, ?, ?, ?, ?, NULL, NULL, ?, 'CVM_LAMINA',
                                    ?, ?, ?, ?, 'PDF_TEXT', ?, 'PENDING_REVIEW')
                            ON CONFLICT DO NOTHING
                            """, UUID.randomUUID(), instrumentId, ruleCode, numeric, valueText,
                            Objects.toString(rule.get("unit"), "TEXT"),
                            List.of("applicationQuotation", "applicationSettlement", "redemptionQuotation", "redemptionSettlement").contains(ruleCode),
                            sourceUrl, sourceHash, page,
                            Objects.toString(rule.get("evidenceText"), ""),
                            confidence);
                    if (inserted > 0) imported++;
                    else alreadyPresent++;
                }
            }
            return Map.of("instrumentId", instrumentId, "cnpj", cnpj,
                    "imported", imported, "alreadyPresent", alreadyPresent,
                    "totalAvailable", response == null ? 0 : response.size());
        } catch (RestClientResponseException exception) {
            throw new ResponseStatusException(exception.getStatusCode(),
                    exception.getResponseBodyAsString(), exception);
        } catch (ResourceAccessException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                    "Market Data service is temporarily unreachable.", exception);
        }
    }

    public record CvmFundOnboardingRequest(String cnpj, String entityType, String entityId) {}
}
