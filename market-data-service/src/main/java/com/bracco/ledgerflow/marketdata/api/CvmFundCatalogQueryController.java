package com.bracco.ledgerflow.marketdata.api;

import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/**
 * Search-only CVM catalogue API. It never creates Core instruments; onboarding is demand-driven.
 */
@RestController
@RequestMapping("/api/catalog/cvm/funds")
public class CvmFundCatalogQueryController {

    private final JdbcTemplate jdbc;
    private final String importToken;

    public CvmFundCatalogQueryController(JdbcTemplate jdbc,
            @Value("${app.market-data.import-token:}") String importToken) {
        this.jdbc = jdbc;
        this.importToken = importToken == null ? "" : importToken.trim();
    }

    @GetMapping
    public List<Map<String, Object>> search(
            @RequestHeader(name = "X-Market-Data-Import-Token", required = false) String providedToken,
            @RequestParam String q,
            @RequestParam(defaultValue = "30") int limit) {
        authorize(providedToken);
        if (q == null || q.isBlank() || q.trim().length() < 2) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Search with at least two characters.");
        }
        String term = q.trim();
        String cnpj = term.replaceAll("\\D", "");
        String pattern = "%" + term + "%";
        int safeLimit = Math.max(1, Math.min(limit, 50));
        return jdbc.queryForList("""
                SELECT entity_type AS "entityType", entity_id AS "entityId", cnpj,
                       name, status, official_code AS "officialCode", parent_id AS "parentId",
                       parent_fund_id AS "parentFundId"
                FROM (
                    SELECT 'FUND' AS entity_type, f.id_registro_fundo AS entity_id,
                           f.cnpj_fundo AS cnpj, f.denominacao_social AS name,
                           f.situacao AS status, f.codigo_cvm AS official_code,
                           NULL::varchar AS parent_id, NULL::varchar AS parent_fund_id
                    FROM cvm_funds f
                    WHERE f.cnpj_fundo = NULLIF(?, '')
                       OR f.denominacao_social ILIKE ?
                    UNION ALL
                    SELECT 'CLASS', c.id_registro_classe, c.cnpj_classe,
                           c.denominacao_social, c.situacao, c.codigo_cvm,
                           c.id_registro_fundo, c.id_registro_fundo
                    FROM cvm_fund_classes c
                    WHERE c.cnpj_classe = NULLIF(?, '')
                       OR c.denominacao_social ILIKE ?
                    UNION ALL
                    SELECT 'SUBCLASS', s.id_subclasse, c.cnpj_classe,
                           s.denominacao_social, s.situacao, s.codigo_cvm,
                           s.id_registro_classe, c.id_registro_fundo
                    FROM cvm_fund_subclasses s
                    JOIN cvm_fund_classes c ON c.id_registro_classe = s.id_registro_classe
                    WHERE c.cnpj_classe = NULLIF(?, '')
                       OR s.denominacao_social ILIKE ?
                ) matches
                ORDER BY CASE WHEN cnpj = NULLIF(?, '') THEN 0 ELSE 1 END, name
                LIMIT ?
                """, cnpj, pattern, cnpj, pattern, cnpj, pattern, cnpj, safeLimit);
    }


    @GetMapping("/rules")
    public List<Map<String, Object>> rules(
            @RequestHeader(name = "X-Market-Data-Import-Token", required = false) String providedToken,
            @RequestParam String cnpj) {
        authorize(providedToken);
        String normalized = cnpj == null ? "" : cnpj.replaceAll("\\D", "");
        if (!normalized.matches("[0-9]{14}")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A valid 14-digit CNPJ is required.");
        }
        return jdbc.queryForList("""
                SELECT r.id AS "sourceRuleId", r.cnpj, r.rule_code AS "ruleCode",
                       r.value_numeric AS "valueNumeric", r.value_text AS "valueText",
                       r.unit, d.original_url AS "sourceDocumentUrl",
                       d.content_sha256 AS "sourceDocumentSha256",
                       r.source_page AS "sourcePage", r.evidence_text AS "evidenceText",
                       r.extraction_method AS "extractionMethod", r.confidence,
                       r.review_status AS "reviewStatus", d.document_title AS "documentTitle"
                  FROM cvm_fund_rules r
                  LEFT JOIN cvm_fund_documents d ON d.id = r.source_document_id
                 WHERE r.cnpj = ?
                   AND r.review_status <> 'REJECTED'
                 ORDER BY r.extracted_at DESC, r.rule_code
                """, normalized);
    }

    private void authorize(String providedToken) {
        if (importToken.isBlank() || providedToken == null || !constantTimeEquals(importToken, providedToken.trim())) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid Market Data token.");
        }
    }

    private boolean constantTimeEquals(String expected, String actual) {
        return java.security.MessageDigest.isEqual(
                expected.getBytes(java.nio.charset.StandardCharsets.UTF_8),
                actual.getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }
}
