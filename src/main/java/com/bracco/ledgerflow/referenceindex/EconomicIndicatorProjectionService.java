package com.bracco.ledgerflow.referenceindex;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.sql.Timestamp;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import com.github.f4b6a3.uuid.UuidCreator;

@Service
public class EconomicIndicatorProjectionService {

    private final JdbcTemplate jdbc;

    public EconomicIndicatorProjectionService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Transactional
    public void applyMarketIndicatorObservationUpdated(JsonNode event) {
        JsonNode data = event.get("data");
        if (data == null || !data.isObject()) {
            throw new IllegalArgumentException("Economic indicator event data is required");
        }
        String canonicalCode = requiredText(data, "canonicalCode");
        String indicatorName = requiredText(data, "indicatorName");
        String providerCode = requiredText(data, "providerCode");
        String sourceRecordKey = requiredText(data, "sourceRecordKey");
        LocalDate referenceDate = LocalDate.parse(requiredText(data, "referenceDate"));
        BigDecimal value = new BigDecimal(requiredText(data, "value"));
        String unit = requiredText(data, "unit");
        Instant observedAt = Instant.parse(requiredText(data, "observedAt"));

        jdbc.update("""
                INSERT INTO public.market_data_indicator_observations
                    (id, canonical_code, indicator_name, provider_code, source_record_key,
                     reference_date, value, unit, observed_at, recorded_at, updated_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
                ON CONFLICT (provider_code, source_record_key)
                DO UPDATE SET canonical_code = EXCLUDED.canonical_code,
                    indicator_name = EXCLUDED.indicator_name,
                    reference_date = EXCLUDED.reference_date,
                    value = EXCLUDED.value,
                    unit = EXCLUDED.unit,
                    observed_at = EXCLUDED.observed_at,
                    updated_at = CURRENT_TIMESTAMP
                WHERE public.market_data_indicator_observations.canonical_code IS DISTINCT FROM EXCLUDED.canonical_code
                   OR public.market_data_indicator_observations.indicator_name IS DISTINCT FROM EXCLUDED.indicator_name
                   OR public.market_data_indicator_observations.reference_date IS DISTINCT FROM EXCLUDED.reference_date
                   OR public.market_data_indicator_observations.value IS DISTINCT FROM EXCLUDED.value
                   OR public.market_data_indicator_observations.unit IS DISTINCT FROM EXCLUDED.unit
                   OR public.market_data_indicator_observations.observed_at IS DISTINCT FROM EXCLUDED.observed_at
                """, UuidCreator.getTimeOrderedEpoch(), canonicalCode, indicatorName, providerCode,
                sourceRecordKey, referenceDate, value, unit, Timestamp.from(observedAt));
    }

    private String requiredText(JsonNode node, String field) {
        JsonNode value = node.get(field);
        if (value == null || value.isNull() || value.asString().isBlank()) {
            throw new IllegalArgumentException("Economic indicator event field '" + field + "' is required");
        }
        return value.asString();
    }
}
