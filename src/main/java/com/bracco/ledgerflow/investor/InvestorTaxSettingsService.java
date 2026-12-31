package com.bracco.ledgerflow.investor;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class InvestorTaxSettingsService {
    private final JdbcTemplate jdbc;

    public InvestorTaxSettingsService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Transactional(readOnly = true)
    public List<Map<String, Object>> history(UUID investorId, UUID ownerId) {
        requireInvestor(investorId, ownerId, false);
        return jdbc.queryForList("""
                SELECT id, income_tax_enabled AS "incomeTaxEnabled",
                       iof_enabled AS "iofEnabled", effective_from AS "effectiveFrom",
                       effective_to AS "effectiveTo", reason, evidence_reference AS "evidenceReference",
                       created_at AS "createdAt"
                  FROM public.investor_tax_settings
                 WHERE investor_id = ? AND owner_id = ?
                 ORDER BY effective_from DESC, created_at DESC, id DESC
                """, investorId, ownerId);
    }

    @Transactional(readOnly = true)
    public TaxSettings effective(UUID investorId, UUID ownerId, LocalDate date) {
        requireInvestor(investorId, ownerId, false);
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT id, income_tax_enabled AS "incomeTaxEnabled",
                       iof_enabled AS "iofEnabled", effective_from AS "effectiveFrom",
                       effective_to AS "effectiveTo", reason, evidence_reference AS "evidenceReference"
                  FROM public.investor_tax_settings
                 WHERE investor_id = ? AND owner_id = ?
                   AND effective_from <= ? AND (effective_to IS NULL OR effective_to >= ?)
                 ORDER BY effective_from DESC, created_at DESC, id DESC LIMIT 1
                """, investorId, ownerId, date, date);
        if (rows.isEmpty()) return new TaxSettings(null, true, true, null, null, null, null);
        Map<String, Object> row = rows.getFirst();
        return new TaxSettings((UUID) row.get("id"), (Boolean) row.get("incomeTaxEnabled"), (Boolean) row.get("iofEnabled"),
                (LocalDate) row.get("effectiveFrom"), (LocalDate) row.get("effectiveTo"),
                (String) row.get("reason"), (String) row.get("evidenceReference"));
    }

    @Transactional
    public Map<String, Object> schedule(UUID investorId, UUID ownerId, boolean incomeTaxEnabled,
            boolean iofEnabled, LocalDate effectiveFrom, LocalDate effectiveTo,
            String reason, String evidenceReference) {
        if (effectiveFrom == null || (effectiveTo != null && effectiveTo.isBefore(effectiveFrom))) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid investor tax settings effective period");
        }
        if (!incomeTaxEnabled || !iofEnabled) {
            if (reason == null || reason.isBlank()) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "A reason is required when IR or IOF collection is disabled");
            }
        }
        String normalizedReason = reason == null || reason.isBlank() ? null : reason.trim();
        String normalizedEvidence = evidenceReference == null || evidenceReference.isBlank()
                ? null : evidenceReference.trim();
        if (normalizedReason != null && normalizedReason.length() > 500
                || normalizedEvidence != null && normalizedEvidence.length() > 1000) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Tax settings reason or evidence is too long");
        }
        requireInvestor(investorId, ownerId, true);
        // Tax settings are append-only effective-dated overrides. A temporary period can
        // end and allow an earlier open-ended setting to resume; a permanent period
        // supersedes earlier settings from its effective date onward.
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO public.investor_tax_settings (
                    id, owner_id, investor_id, income_tax_enabled, iof_enabled,
                    effective_from, effective_to, reason, evidence_reference
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
                """, id, ownerId, investorId, incomeTaxEnabled, iofEnabled,
                effectiveFrom, effectiveTo, normalizedReason, normalizedEvidence);
        return jdbc.queryForMap("""
                SELECT id, income_tax_enabled AS "incomeTaxEnabled",
                       iof_enabled AS "iofEnabled", effective_from AS "effectiveFrom",
                       effective_to AS "effectiveTo", reason, evidence_reference AS "evidenceReference",
                       created_at AS "createdAt"
                  FROM public.investor_tax_settings WHERE id = ?
                """, id);
    }

    private void requireInvestor(UUID investorId, UUID ownerId, boolean lock) {
        String sql = "SELECT id FROM public.investors WHERE id = ? AND owner_id = ?"
                + (lock ? " FOR UPDATE" : "");
        List<UUID> rows = jdbc.query(sql, (rs, row) -> rs.getObject("id", UUID.class), investorId, ownerId);
        if (rows.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Investor not found");
    }

    public record TaxSettings(UUID id, boolean incomeTaxEnabled, boolean iofEnabled,
            LocalDate effectiveFrom, LocalDate effectiveTo, String reason, String evidenceReference) { }
}

