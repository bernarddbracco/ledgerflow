package com.bracco.ledgerflow.fund;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.transaction.annotation.Transactional;

/** Fund rules and reusable service-provider catalogue endpoints. */
@RestController
public class FundAdministrationController {

    private static final List<String> ESSENTIAL_RULES = List.of(
            "applicationQuotation", "applicationSettlement", "redemptionQuotation", "redemptionSettlement");
    private static final List<String> RULE_UNITS = List.of(
            "BUSINESS_DAYS", "CALENDAR_DAYS", "PERCENTAGE", "CURRENCY",
            "AMOUNT", "TEXT", "BOOLEAN", "MONTHS");
    private static final List<String> PROVIDER_ROLES = List.of("ADMINISTRATOR", "MANAGER", "CUSTODIAN");

    private final JdbcTemplate jdbc;

    public FundAdministrationController(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @GetMapping("/api/instruments/{instrumentId}/fund-rules")
    public List<Map<String, Object>> listFundRules(@PathVariable UUID instrumentId) {
        requireFundInstrument(instrumentId);
        return jdbc.query("""
                SELECT id, instrument_id, rule_code, value_numeric, value_text, unit,
                       effective_from, effective_to, is_essential, source_type,
                       source_document_url, source_document_sha256, source_page,
                       evidence_text, extraction_method, confidence, review_status,
                       created_at, updated_at
                  FROM fund_rules
                 WHERE instrument_id = ?
                 ORDER BY is_essential DESC, rule_code, effective_from DESC
                """, this::ruleRow, instrumentId);
    }

    @PostMapping("/api/instruments/{instrumentId}/fund-rules")
    @Transactional
    @ResponseStatus(HttpStatus.CREATED)
    public Map<String, Object> createFundRule(@PathVariable UUID instrumentId,
            @Valid @RequestBody FundRuleRequest request) {
        requireFundInstrument(instrumentId);
        if (!RULE_UNITS.contains(request.unit())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unsupported fund-rule unit");
        }
        if (request.valueNumeric() == null && (request.valueText() == null || request.valueText().isBlank())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A numeric or textual rule value is required");
        }
        if (request.confidence() != null && (request.confidence().signum() < 0
                || request.confidence().compareTo(BigDecimal.ONE) > 0)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Confidence must be between 0 and 1");
        }
        if (request.sourcePage() != null && request.sourcePage() < 1) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Source page must be positive");
        }
        if (request.effectiveTo() != null && request.effectiveFrom() != null
                && request.effectiveTo().isBefore(request.effectiveFrom())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Rule end date cannot precede start date");
        }
        if (request.effectiveFrom() != null && hasOverlappingRule(instrumentId, request.ruleCode(), request.effectiveFrom(), request.effectiveTo())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "This rule already has a record with an overlapping validity period");
        }
        String sourceType = request.sourceType() == null ? "MANUAL" : request.sourceType();
        String extractionMethod = request.extractionMethod() == null ? "MANUAL" : request.extractionMethod();
        String reviewStatus = request.reviewStatus() == null ? "PENDING_REVIEW" : request.reviewStatus();
        if (!List.of("CVM_REGULATION", "CVM_PROSPECTUS", "CVM_FORM", "CVM_LAMINA", "MANUAL", "OTHER").contains(sourceType)
                || !List.of("JAVA_RULE", "PDF_TEXT", "OCR", "MANUAL").contains(extractionMethod)
                || !List.of("PENDING_REVIEW", "CONFIRMED", "REJECTED").contains(reviewStatus)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unsupported source, extraction or review status");
        }
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO fund_rules
                (id, instrument_id, rule_code, value_numeric, value_text, unit, effective_from, effective_to,
                 is_essential, source_type, source_document_url, source_document_sha256, source_page,
                 evidence_text, extraction_method, confidence, review_status)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """, id, instrumentId, request.ruleCode(), request.valueNumeric(), request.valueText(),
                request.unit(), request.effectiveFrom(), request.effectiveTo(),
                ESSENTIAL_RULES.contains(request.ruleCode()), sourceType, request.sourceDocumentUrl(),
                request.sourceDocumentSha256(), request.sourcePage(), request.evidenceText(),
                extractionMethod, request.confidence(), reviewStatus);
        return jdbc.queryForObject("""
                SELECT id, instrument_id, rule_code, value_numeric, value_text, unit,
                       effective_from, effective_to, is_essential, source_type,
                       source_document_url, source_document_sha256, source_page,
                       evidence_text, extraction_method, confidence, review_status,
                       created_at, updated_at
                  FROM fund_rules WHERE id = ?
                """, this::ruleRow, id);
    }

    @PostMapping("/api/instruments/{instrumentId}/fund-rules/batch")
    @Transactional
    @ResponseStatus(HttpStatus.OK)
    public List<Map<String, Object>> saveFundRulesBatch(@PathVariable UUID instrumentId,
            @Valid @RequestBody FundRulesBatchRequest request) {
        requireFundInstrument(instrumentId);
        if (request.effectiveFrom() == null || request.rules() == null || request.rules().isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A start date and at least one fund rule are required");
        }
        if (request.rules().stream().map(FundRuleBatchItem::ruleCode).distinct().count() != request.rules().size()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A rule can appear only once in a batch");
        }

        for (FundRuleBatchItem item : request.rules()) {
            validateFundRule(item.ruleCode(), item.valueNumeric(), item.valueText(), item.unit(),
                    item.confidence(), item.sourcePage(), item.sourceType(), item.extractionMethod(), item.reviewStatus());
            UUID previousId = item.id();
            Map<String, Object> previous = null;
            if (previousId != null) {
                List<Map<String, Object>> rows = jdbc.queryForList(
                        "SELECT id, rule_code, effective_from FROM fund_rules WHERE id = ? AND instrument_id = ?",
                        previousId, instrumentId);
                if (rows.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Fund rule not found");
                previous = rows.getFirst();
                if (!item.ruleCode().equals(previous.get("rule_code"))) {
                    throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A rule version cannot change its rule type");
                }
            } else {
                List<Map<String, Object>> rows = jdbc.queryForList("""
                        SELECT id, effective_from FROM fund_rules
                         WHERE instrument_id = ? AND rule_code = ?
                         ORDER BY effective_from DESC, created_at DESC LIMIT 1
                        """, instrumentId, item.ruleCode());
                if (!rows.isEmpty()) previous = rows.getFirst();
            }

            String previousStartText = previous == null ? null : String.valueOf(previous.get("effective_from"));
            boolean sameVersion = previous != null
                    && request.effectiveFrom().toString().equals(previousStartText);
            if (previous != null && !sameVersion) {
                LocalDate previousStart = LocalDate.parse(previousStartText);
                if (!request.effectiveFrom().isAfter(previousStart)) {
                    throw new ResponseStatusException(HttpStatus.CONFLICT,
                            "A new rule version must start after the previous version");
                }
                jdbc.update("""
                        UPDATE fund_rules SET effective_to = ?, updated_at = CURRENT_TIMESTAMP
                         WHERE instrument_id = ? AND rule_code = ? AND effective_from < ?
                           AND (effective_to IS NULL OR effective_to >= ?)
                        """, request.effectiveFrom().minusDays(1), instrumentId, item.ruleCode(),
                        request.effectiveFrom(), request.effectiveFrom());
            }

            String sourceType = item.sourceType() == null ? "MANUAL" : item.sourceType();
            String extractionMethod = item.extractionMethod() == null ? "MANUAL" : item.extractionMethod();
            String reviewStatus = item.reviewStatus() == null ? "PENDING_REVIEW" : item.reviewStatus();
            if (sameVersion) {
                jdbc.update("""
                        UPDATE fund_rules SET value_numeric = ?, value_text = ?, unit = ?,
                            effective_to = NULL, source_type = ?, source_document_url = ?,
                            source_document_sha256 = ?, source_page = ?, evidence_text = ?,
                            extraction_method = ?, confidence = ?, review_status = ?,
                            updated_at = CURRENT_TIMESTAMP
                         WHERE id = ? AND instrument_id = ?
                        """, item.valueNumeric(), item.valueText(), item.unit(), sourceType,
                        item.sourceDocumentUrl(), item.sourceDocumentSha256(), item.sourcePage(),
                        item.evidenceText(), extractionMethod, item.confidence(), reviewStatus,
                        previous.get("id"), instrumentId);
            } else {
                UUID id = UUID.randomUUID();
                jdbc.update("""
                        INSERT INTO fund_rules
                        (id, instrument_id, rule_code, value_numeric, value_text, unit, effective_from, effective_to,
                         is_essential, source_type, source_document_url, source_document_sha256, source_page,
                         evidence_text, extraction_method, confidence, review_status)
                        VALUES (?, ?, ?, ?, ?, ?, ?, NULL, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                        """, id, instrumentId, item.ruleCode(), item.valueNumeric(), item.valueText(),
                        item.unit(), request.effectiveFrom(), ESSENTIAL_RULES.contains(item.ruleCode()),
                        sourceType, item.sourceDocumentUrl(), item.sourceDocumentSha256(), item.sourcePage(),
                        item.evidenceText(), extractionMethod, item.confidence(), reviewStatus);
            }
        }
        return jdbc.query("""
                SELECT id, instrument_id, rule_code, value_numeric, value_text, unit,
                       effective_from, effective_to, is_essential, source_type,
                       source_document_url, source_document_sha256, source_page,
                       evidence_text, extraction_method, confidence, review_status,
                       created_at, updated_at
                  FROM fund_rules
                 WHERE instrument_id = ?
                 ORDER BY is_essential DESC, rule_code, effective_from DESC
                """, this::ruleRow, instrumentId);
    }

    private void validateFundRule(String ruleCode, BigDecimal valueNumeric, String valueText, String unit,
            BigDecimal confidence, Integer sourcePage, String sourceType, String extractionMethod, String reviewStatus) {
        if (ruleCode == null || ruleCode.isBlank() || ruleCode.length() > 80
                || !RULE_UNITS.contains(unit)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unsupported fund-rule type or unit");
        }
        if (valueNumeric == null && (valueText == null || valueText.isBlank())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A numeric or textual rule value is required");
        }
        if (confidence != null && (confidence.signum() < 0 || confidence.compareTo(BigDecimal.ONE) > 0)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Confidence must be between 0 and 1");
        }
        if (sourcePage != null && sourcePage < 1) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Source page must be positive");
        }
        if (!List.of("CVM_REGULATION", "CVM_PROSPECTUS", "CVM_FORM", "CVM_LAMINA", "MANUAL", "OTHER")
                .contains(sourceType == null ? "MANUAL" : sourceType)
                || !List.of("JAVA_RULE", "PDF_TEXT", "OCR", "MANUAL").contains(extractionMethod == null ? "MANUAL" : extractionMethod)
                || !List.of("PENDING_REVIEW", "CONFIRMED", "REJECTED").contains(reviewStatus == null ? "PENDING_REVIEW" : reviewStatus)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unsupported source, extraction or review status");
        }
    }

    @PutMapping("/api/instruments/{instrumentId}/fund-rules/{ruleId}")
    @Transactional
    public Map<String, Object> updateFundRule(@PathVariable UUID instrumentId, @PathVariable UUID ruleId,
            @Valid @RequestBody FundRuleRequest request) {
        requireFundInstrument(instrumentId);
        if (!RULE_UNITS.contains(request.unit())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unsupported fund-rule unit");
        }
        if (request.valueNumeric() == null && (request.valueText() == null || request.valueText().isBlank())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A numeric or textual rule value is required");
        }
        if (request.effectiveTo() != null && (request.effectiveFrom() == null
                || request.effectiveTo().isBefore(request.effectiveFrom()))) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Rule end date cannot precede start date");
        }
        Boolean exists = jdbc.queryForObject(
                "SELECT EXISTS (SELECT 1 FROM fund_rules WHERE id = ? AND instrument_id = ?)",
                Boolean.class, ruleId, instrumentId);
        if (!Boolean.TRUE.equals(exists)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Fund rule not found");
        }
        if (request.effectiveFrom() != null && hasOverlappingRule(instrumentId, request.ruleCode(), request.effectiveFrom(), request.effectiveTo(), ruleId)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "This rule already has a record with an overlapping validity period");
        }
        String sourceType = request.sourceType() == null ? "MANUAL" : request.sourceType();
        String extractionMethod = request.extractionMethod() == null ? "MANUAL" : request.extractionMethod();
        String reviewStatus = request.reviewStatus() == null ? "PENDING_REVIEW" : request.reviewStatus();
        if (!List.of("CVM_REGULATION", "CVM_PROSPECTUS", "CVM_FORM", "CVM_LAMINA", "MANUAL", "OTHER").contains(sourceType)
                || !List.of("JAVA_RULE", "PDF_TEXT", "OCR", "MANUAL").contains(extractionMethod)
                || !List.of("PENDING_REVIEW", "CONFIRMED", "REJECTED").contains(reviewStatus)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unsupported source, extraction or review status");
        }
        jdbc.update("""
                UPDATE fund_rules SET rule_code = ?, value_numeric = ?, value_text = ?, unit = ?,
                    effective_from = ?, effective_to = ?, is_essential = ?, source_type = ?,
                    source_document_url = ?, source_document_sha256 = ?, source_page = ?,
                    evidence_text = ?, extraction_method = ?, confidence = ?, review_status = ?,
                    updated_at = CURRENT_TIMESTAMP
                WHERE id = ? AND instrument_id = ?
                """, request.ruleCode(), request.valueNumeric(), request.valueText(), request.unit(),
                request.effectiveFrom(), request.effectiveTo(), ESSENTIAL_RULES.contains(request.ruleCode()),
                sourceType, request.sourceDocumentUrl(), request.sourceDocumentSha256(), request.sourcePage(),
                request.evidenceText(), extractionMethod, request.confidence(), reviewStatus, ruleId, instrumentId);
        return jdbc.queryForObject("""
                SELECT id, instrument_id, rule_code, value_numeric, value_text, unit,
                       effective_from, effective_to, is_essential, source_type,
                       source_document_url, source_document_sha256, source_page,
                       evidence_text, extraction_method, confidence, review_status,
                       created_at, updated_at
                  FROM fund_rules WHERE id = ?
                """, this::ruleRow, ruleId);
    }

    @GetMapping("/api/fund-service-providers")
    public List<Map<String, Object>> searchFundServiceProviders(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String role) {
        if (role != null && !PROVIDER_ROLES.contains(role)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unsupported service-provider role");
        }
        String query = q == null ? "" : q.trim();
        return jdbc.query("""
                SELECT p.id, p.cnpj, p.legal_name, p.cvm_code, p.country_code, p.status,
                       COALESCE(array_agg(r.role) FILTER (WHERE r.role IS NOT NULL), ARRAY[]::varchar[]) AS roles
                  FROM fund_service_providers p
                  LEFT JOIN fund_service_provider_roles r ON r.provider_id = p.id
                 WHERE (? = '' OR p.legal_name ILIKE '%' || ? || '%' OR COALESCE(p.cnpj, '') LIKE '%' || ? || '%')
                   AND (? = '' OR EXISTS (
                       SELECT 1 FROM fund_service_provider_roles role_filter
                        WHERE role_filter.provider_id = p.id AND role_filter.role = ?))
                 GROUP BY p.id
                 ORDER BY p.legal_name
                 LIMIT 100
                """, (rs, rowNum) -> Map.of(
                        "id", rs.getObject("id", UUID.class),
                        "cnpj", nullable(rs, "cnpj"),
                        "legalName", rs.getString("legal_name"),
                        "cvmCode", nullable(rs, "cvm_code"),
                        "countryCode", rs.getString("country_code"),
                        "status", rs.getString("status"),
                        "roles", List.of((String[]) rs.getArray("roles").getArray())),
                query, query, query, role == null ? "" : role, role == null ? "" : role);
    }

    @PostMapping("/api/fund-service-providers")
    @Transactional
    @ResponseStatus(HttpStatus.CREATED)
    public Map<String, Object> createFundServiceProvider(@Valid @RequestBody FundServiceProviderRequest request) {
        String normalized = request.legalName().trim().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
        String cnpj = request.cnpj() == null ? null : request.cnpj().replaceAll("\\D", "");
        if (cnpj != null && !cnpj.isBlank() && !cnpj.matches("\\d{14}")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "CNPJ must contain 14 digits");
        }
        String sourceType = request.sourceType() == null ? "MANUAL" : request.sourceType();
        if (!List.of("CVM", "MANUAL", "OTHER").contains(sourceType)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unsupported provider source type");
        }
        List<String> roles = request.roles() == null || request.roles().isEmpty()
                ? List.of() : request.roles().stream().distinct().toList();
        if (roles.isEmpty() || roles.stream().anyMatch(value -> !PROVIDER_ROLES.contains(value))) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "At least one valid provider role is required");
        }
        Boolean exists = jdbc.queryForObject("""
                SELECT EXISTS (SELECT 1 FROM fund_service_providers
                    WHERE normalized_legal_name = ? OR (? IS NOT NULL AND cnpj = ?))
                """, Boolean.class, normalized, cnpj, cnpj);
        if (Boolean.TRUE.equals(exists)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Provider already exists. Search and select the existing entity.");
        }
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO fund_service_providers
                (id, cnpj, legal_name, normalized_legal_name, cvm_code, country_code, source_type)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                """, id, blankToNull(cnpj), request.legalName().trim(), normalized,
                request.cvmCode(), request.countryCode() == null ? "BR" : request.countryCode().toUpperCase(Locale.ROOT),
                sourceType);
        for (String providerRole : roles) {
            jdbc.update("INSERT INTO fund_service_provider_roles (provider_id, role) VALUES (?, ?)", id, providerRole);
        }
        return Map.of("id", id, "cnpj", blankToNull(cnpj) == null ? "" : cnpj,
                "legalName", request.legalName().trim(), "cvmCode", request.cvmCode() == null ? "" : request.cvmCode(),
                "countryCode", request.countryCode() == null ? "BR" : request.countryCode().toUpperCase(Locale.ROOT),
                "status", "ACTIVE", "roles", roles);
    }

    @PutMapping("/api/instruments/{instrumentId}/issuer")
    @Transactional
    public Map<String, Object> assignFundIssuer(@PathVariable UUID instrumentId,
            @Valid @RequestBody FundIssuerAssignmentRequest request) {
        requireFundInstrument(instrumentId);
        List<Map<String, Object>> issuers = jdbc.queryForList(
                "SELECT id, code, name FROM issuers WHERE id = ?", request.issuerId());
        if (issuers.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Issuer not found");
        Map<String, Object> issuer = issuers.getFirst();
        jdbc.update("UPDATE investment_instruments SET issuer_id = ?, issuer = ? WHERE id = ?",
                request.issuerId(), issuer.get("name"), instrumentId);
        return Map.of("instrumentId", instrumentId, "issuerId", request.issuerId(),
                "issuerCode", issuer.get("code"), "issuerName", issuer.get("name"));
    }

    @PostMapping("/api/instruments/{instrumentId}/fund-providers")
    @Transactional
    @ResponseStatus(HttpStatus.CREATED)
    public Map<String, Object> assignFundProvider(@PathVariable UUID instrumentId,
            @Valid @RequestBody FundProviderAssignmentRequest request) {
        requireFundInstrument(instrumentId);
        if (!PROVIDER_ROLES.contains(request.role())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unsupported service-provider role");
        }
        if (request.effectiveTo() != null && request.effectiveFrom() != null
                && request.effectiveTo().isBefore(request.effectiveFrom())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "End date cannot precede start date");
        }
        Boolean exists = jdbc.queryForObject("SELECT EXISTS (SELECT 1 FROM fund_service_providers WHERE id = ? AND status = 'ACTIVE')",
                Boolean.class, request.providerId());
        if (!Boolean.TRUE.equals(exists)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Active fund service provider not found");
        }
        Boolean roleExists = jdbc.queryForObject("""
                SELECT EXISTS (SELECT 1 FROM fund_service_provider_roles WHERE provider_id = ? AND role = ?)
                """, Boolean.class, request.providerId(), request.role());
        if (!Boolean.TRUE.equals(roleExists)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Provider is not registered for the selected role");
        }
        String sourceType = request.sourceType() == null ? "MANUAL" : request.sourceType();
        if (!List.of("CVM", "MANUAL", "OTHER").contains(sourceType)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unsupported provider source type");
        }
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO investment_instrument_fund_providers
                (id, instrument_id, provider_id, role, effective_from, effective_to, source_type)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                """, id, instrumentId, request.providerId(), request.role(),
                request.effectiveFrom(), request.effectiveTo(),
                sourceType);
        return jdbc.queryForMap("""
                SELECT link.id, link.instrument_id, link.provider_id, p.legal_name,
                       p.cnpj, link.role, link.effective_from, link.effective_to, link.source_type
                  FROM investment_instrument_fund_providers link
                  JOIN fund_service_providers p ON p.id = link.provider_id
                 WHERE link.id = ?
                """, id);
    }

    @GetMapping("/api/instruments/{instrumentId}/fund-providers")
    public List<Map<String, Object>> listFundProviders(@PathVariable UUID instrumentId) {
        requireFundInstrument(instrumentId);
        return jdbc.queryForList("""
                SELECT link.id, link.instrument_id, link.provider_id, p.legal_name,
                       p.cnpj, link.role, link.effective_from, link.effective_to, link.source_type
                  FROM investment_instrument_fund_providers link
                  JOIN fund_service_providers p ON p.id = link.provider_id
                 WHERE link.instrument_id = ?
                 ORDER BY link.role, link.effective_from DESC NULLS LAST
                """, instrumentId);
    }

    private void requireFundInstrument(UUID id) {
        Boolean exists = jdbc.queryForObject("""
                SELECT EXISTS (SELECT 1 FROM investment_instruments
                    WHERE id = ? AND asset_class IN ('INVESTMENT_FUND', 'ETF', 'REAL_ESTATE_FUND'))
                """, Boolean.class, id);
        if (!Boolean.TRUE.equals(exists)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Fund instrument not found");
        }
    }

    private boolean hasOverlappingRule(UUID instrumentId, String code, LocalDate from, LocalDate to) {
        return hasOverlappingRule(instrumentId, code, from, to, null);
    }

    private boolean hasOverlappingRule(UUID instrumentId, String code, LocalDate from, LocalDate to, UUID excludeId) {
        String sql = "SELECT EXISTS (SELECT 1 FROM fund_rules WHERE instrument_id = ? AND rule_code = ? "
                + "AND effective_from <= COALESCE(?, DATE '9999-12-31') "
                + "AND COALESCE(effective_to, DATE '9999-12-31') >= ?"
                + (excludeId == null ? "" : " AND id <> ?") + ")";
        Boolean overlap = excludeId == null
                ? jdbc.queryForObject(sql, Boolean.class, instrumentId, code, to, from)
                : jdbc.queryForObject(sql, Boolean.class, instrumentId, code, to, from, excludeId);
        return Boolean.TRUE.equals(overlap);
    }

    private Map<String, Object> ruleRow(ResultSet rs, int rowNum) throws SQLException {
        return Map.ofEntries(
                Map.entry("id", rs.getObject("id", UUID.class)),
                Map.entry("instrumentId", rs.getObject("instrument_id", UUID.class)),
                Map.entry("ruleCode", rs.getString("rule_code")),
                Map.entry("valueNumeric", rs.getBigDecimal("value_numeric") == null ? "" : rs.getBigDecimal("value_numeric")),
                Map.entry("valueText", nullable(rs, "value_text")),
                Map.entry("unit", rs.getString("unit")),
                Map.entry("effectiveFrom", rs.getDate("effective_from") == null ? "" : rs.getDate("effective_from").toLocalDate()),
                Map.entry("effectiveTo", rs.getDate("effective_to") == null ? "" : rs.getDate("effective_to").toLocalDate()),
                Map.entry("essential", rs.getBoolean("is_essential")),
                Map.entry("sourceType", rs.getString("source_type")),
                Map.entry("sourceDocumentUrl", nullable(rs, "source_document_url")),
                Map.entry("sourceDocumentSha256", nullable(rs, "source_document_sha256")),
                Map.entry("sourcePage", rs.getObject("source_page") == null ? "" : rs.getInt("source_page")),
                Map.entry("evidenceText", nullable(rs, "evidence_text")),
                Map.entry("extractionMethod", rs.getString("extraction_method")),
                Map.entry("confidence", rs.getBigDecimal("confidence") == null ? "" : rs.getBigDecimal("confidence")),
                Map.entry("reviewStatus", rs.getString("review_status")),
                Map.entry("createdAt", rs.getTimestamp("created_at").toInstant()),
                Map.entry("updatedAt", rs.getTimestamp("updated_at").toInstant()));
    }

    private String nullable(ResultSet rs, String column) throws SQLException {
        String value = rs.getString(column);
        return value == null ? "" : value;
    }

    private String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value;
    }

    public record FundRulesBatchRequest(@NotNull LocalDate effectiveFrom,
            @jakarta.validation.Valid @jakarta.validation.constraints.NotEmpty List<FundRuleBatchItem> rules) {}

    public record FundRuleBatchItem(UUID id,
            @NotBlank @Size(max = 80) String ruleCode,
            BigDecimal valueNumeric,
            @Size(max = 2000) String valueText,
            @NotBlank String unit,
            @Size(max = 40) String sourceType,
            @Size(max = 1500) String sourceDocumentUrl,
            @Pattern(regexp = "^[a-fA-F0-9]{64}$") String sourceDocumentSha256,
            Integer sourcePage,
            @Size(max = 4000) String evidenceText,
            @Size(max = 30) String extractionMethod,
            BigDecimal confidence,
            @Size(max = 30) String reviewStatus) {}

    public record FundRuleRequest(
            @NotBlank @Size(max = 80) String ruleCode,
            BigDecimal valueNumeric,
            @Size(max = 2000) String valueText,
            @NotBlank String unit,
            LocalDate effectiveFrom,
            LocalDate effectiveTo,
            @Size(max = 40) String sourceType,
            @Size(max = 1500) String sourceDocumentUrl,
            @Pattern(regexp = "^[a-fA-F0-9]{64}$") String sourceDocumentSha256,
            Integer sourcePage,
            @Size(max = 4000) String evidenceText,
            @Size(max = 30) String extractionMethod,
            BigDecimal confidence,
            @Size(max = 30) String reviewStatus) {}

    public record FundServiceProviderRequest(
            @Size(max = 18) String cnpj,
            @NotBlank @Size(max = 250) String legalName,
            @Size(max = 50) String cvmCode,
            @Pattern(regexp = "^[A-Za-z]{2}$") String countryCode,
            List<String> roles,
            @Size(max = 30) String sourceType) {}

    public record FundIssuerAssignmentRequest(@NotNull UUID issuerId) {}

    public record FundProviderAssignmentRequest(
            @NotNull UUID providerId,
            @NotBlank String role,
            LocalDate effectiveFrom,
            LocalDate effectiveTo,
            @Size(max = 30) String sourceType) {}
}
