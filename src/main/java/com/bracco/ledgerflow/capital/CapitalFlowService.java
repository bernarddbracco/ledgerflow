package com.bracco.ledgerflow.capital;

import com.bracco.ledgerflow.capital.dto.CapitalFlowResponse;
import com.bracco.ledgerflow.capital.dto.CreateCapitalFlowRequest;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.Currency;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class CapitalFlowService {
    private final JdbcTemplate jdbcTemplate;

    public CapitalFlowService(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Transactional
    public CapitalFlowResponse create(UUID ownerId, CreateCapitalFlowRequest request) {
        if (ownerId == null || request == null) {
            throw new IllegalArgumentException("Owner and capital flow are required");
        }
        String currency = normalizeCurrency(request.currency());
        BigDecimal amount;
        try {
            amount = request.amount().setScale(2, RoundingMode.UNNECESSARY);
        } catch (ArithmeticException exception) {
            throw new IllegalArgumentException("Capital flow amount cannot have more than two decimal places");
        }
        if (amount.signum() <= 0) {
            throw new IllegalArgumentException("Capital flow amount must be greater than zero");
        }
        UUID id = UUID.randomUUID();
        Instant createdAt = Instant.now();
        String description = normalizeOptionalText(request.description());
        String reason = request.reason().trim();
        jdbcTemplate.update("""
                INSERT INTO public.capital_flow_events (
                    id, owner_id, flow_type, effective_date, currency, amount,
                    description, reason, actor, created_at
                )
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """,
                id, ownerId, request.flowType().name(), request.effectiveDate(), currency,
                amount, description, reason, ownerId.toString(), java.sql.Timestamp.from(createdAt));
        return new CapitalFlowResponse(id, request.flowType().name(), request.effectiveDate(),
                currency, amount, description, reason, ownerId.toString(), createdAt);
    }

    @Transactional(readOnly = true)
    public List<CapitalFlowResponse> list(UUID ownerId, String requestedCurrency) {
        if (ownerId == null) throw new IllegalArgumentException("Owner is required");
        if (requestedCurrency == null || requestedCurrency.isBlank()) {
            return jdbcTemplate.query("""
                    SELECT id, flow_type, effective_date, currency, amount, description,
                           reason, actor, created_at
                    FROM public.capital_flow_events
                    WHERE owner_id = ?
                    ORDER BY effective_date DESC, created_at DESC, id DESC
                    LIMIT 500
                    """, (rs, row) -> map(rs), ownerId);
        }
        return jdbcTemplate.query("""
                SELECT id, flow_type, effective_date, currency, amount, description,
                       reason, actor, created_at
                FROM public.capital_flow_events
                WHERE owner_id = ? AND currency = ?
                ORDER BY effective_date DESC, created_at DESC, id DESC
                LIMIT 500
                """, (rs, row) -> map(rs), ownerId, normalizeCurrency(requestedCurrency));
    }

    private String normalizeCurrency(String value) {
        String currency = value == null ? "" : value.trim().toUpperCase(Locale.ROOT);
        try {
            Currency.getInstance(currency);
            return currency;
        } catch (IllegalArgumentException exception) {
            throw new IllegalArgumentException("Unsupported ISO 4217 currency: " + currency);
        }
    }

    private String normalizeOptionalText(String value) {
        if (value == null || value.isBlank()) return null;
        return value.trim();
    }

    private CapitalFlowResponse map(ResultSet rs) throws SQLException {
        return new CapitalFlowResponse(
                rs.getObject("id", UUID.class),
                rs.getString("flow_type"),
                rs.getDate("effective_date").toLocalDate(),
                rs.getString("currency"),
                rs.getBigDecimal("amount"),
                rs.getString("description"),
                rs.getString("reason"),
                rs.getString("actor"),
                rs.getTimestamp("created_at").toInstant());
    }
}
