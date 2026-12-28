package com.bracco.ledgerflow.referenceindex;

import com.bracco.ledgerflow.referenceindex.dto.CreateReferenceIndexObservationRequest;
import com.bracco.ledgerflow.referenceindex.dto.CreateReferenceIndexRequest;
import com.bracco.ledgerflow.referenceindex.dto.ReferenceIndexObservationResponse;
import com.bracco.ledgerflow.referenceindex.dto.ReferenceIndexResponse;
import com.github.f4b6a3.uuid.UuidCreator;
import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ReferenceIndexService {
    private static final MathContext ROOT_CONTEXT = new MathContext(34, RoundingMode.HALF_EVEN);

    private final JdbcTemplate jdbcTemplate;

    public ReferenceIndexService(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Transactional(readOnly = true)
    public List<ReferenceIndexResponse> list() {
        return jdbcTemplate.query("""
                SELECT id, code, name, periodicity, rate_basis, reference_previous_month, active, source, created_at
                FROM public.reference_indices
                ORDER BY active DESC, code
                """, (rs, row) -> mapIndex(rs));
    }

    @Transactional
    public ReferenceIndexResponse create(CreateReferenceIndexRequest request) {
        String code = request.code().trim().toUpperCase(Locale.ROOT);
        String periodicity = request.periodicity().trim().toUpperCase(Locale.ROOT);
        String rateBasis = request.rateBasis().trim().toUpperCase(Locale.ROOT);
        if ("ANNUALIZED_RATE".equals(rateBasis) && !"DAILY".equals(periodicity)) {
            throw new IllegalArgumentException("Annualized rates are supported only for daily indices");
        }
        boolean previousMonth = Boolean.TRUE.equals(request.referencePreviousMonth());
        if (previousMonth && !"MONTHLY".equals(periodicity)) {
            throw new IllegalArgumentException("Previous-month reference is only valid for monthly indices");
        }
        UUID id = UuidCreator.getTimeOrderedEpoch();
        jdbcTemplate.update("""
                INSERT INTO public.reference_indices
                    (id, code, name, periodicity, rate_basis, reference_previous_month, active, source, created_at, updated_at)
                VALUES (?, ?, ?, ?, ?, ?, TRUE, ?, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
                """,
                id, code, request.name().trim(), periodicity, rateBasis, previousMonth, normalizeSource(request.source()));
        return findIndex(id);
    }

    private static final String OBSERVATION_COLUMNS = """
            id, index_id, reference_date, publication_date, value, daily_variation,
            period_business_days, source, created_at, origin, updated_at
            """;

    @Transactional(readOnly = true)
    public List<ReferenceIndexObservationResponse> observations(UUID indexId, UUID userId) {
        requireIndex(indexId);
        return jdbcTemplate.query("SELECT " + OBSERVATION_COLUMNS + """
                FROM public.reference_index_observations
                WHERE index_id = ? AND (origin = 'IMPORTED' OR (origin = 'MANUAL' AND user_id = ?))
                ORDER BY reference_date DESC, origin
                LIMIT 500
                """, (rs, row) -> mapObservation(rs), indexId, userId);
    }

    @Transactional
    public ReferenceIndexObservationResponse addObservation(
            UUID indexId, UUID userId, CreateReferenceIndexObservationRequest request) {
        var calculation = calculateObservation(findIndex(indexId), request);
        UUID id = jdbcTemplate.queryForObject("""
                INSERT INTO public.reference_index_observations
                    (id, index_id, user_id, origin, reference_date, publication_date, value,
                     daily_variation, period_business_days, source, created_at, updated_at)
                VALUES (?, ?, ?, 'MANUAL', ?, ?, ?, ?, ?, ?, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
                ON CONFLICT (index_id, user_id, reference_date) WHERE origin = 'MANUAL'
                DO UPDATE SET publication_date = EXCLUDED.publication_date, value = EXCLUDED.value,
                    daily_variation = EXCLUDED.daily_variation, period_business_days = EXCLUDED.period_business_days,
                    source = EXCLUDED.source, updated_at = CURRENT_TIMESTAMP
                RETURNING id
                """, UUID.class, UuidCreator.getTimeOrderedEpoch(), indexId, userId, request.referenceDate(),
                request.publicationDate(), request.value(), calculation.dailyVariation(),
                calculation.periodBusinessDays(), normalizeSource(request.source()));
        return findVisibleObservation(indexId, userId, id);
    }

    @Transactional
    public ReferenceIndexObservationResponse updateObservation(UUID indexId, UUID userId, UUID id,
            CreateReferenceIndexObservationRequest request) {
        requireManualObservation(indexId, userId, id);
        var calculation = calculateObservation(findIndex(indexId), request);
        try {
            jdbcTemplate.update("""
                    UPDATE public.reference_index_observations
                    SET reference_date = ?, publication_date = ?, value = ?, daily_variation = ?,
                        period_business_days = ?, source = ?, updated_at = CURRENT_TIMESTAMP
                    WHERE id = ? AND index_id = ? AND user_id = ? AND origin = 'MANUAL'
                    """, request.referenceDate(), request.publicationDate(), request.value(),
                    calculation.dailyVariation(), calculation.periodBusinessDays(),
                    normalizeSource(request.source()), id, indexId, userId);
        } catch (org.springframework.dao.DuplicateKeyException exception) {
            throw new org.springframework.web.server.ResponseStatusException(
                    org.springframework.http.HttpStatus.CONFLICT, "A manual observation already exists for this date");
        }
        return findVisibleObservation(indexId, userId, id);
    }

    @Transactional
    public void deleteObservation(UUID indexId, UUID userId, UUID id) {
        requireManualObservation(indexId, userId, id);
        jdbcTemplate.update("""
                DELETE FROM public.reference_index_observations
                WHERE id = ? AND index_id = ? AND user_id = ? AND origin = 'MANUAL'
                """, id, indexId, userId);
    }

    // Internal ingestion entry point for a future market-data integration.
    @Transactional
    public void importObservation(UUID indexId, CreateReferenceIndexObservationRequest request) {
        if (request.source() == null || request.source().isBlank()) {
            throw new IllegalArgumentException("An imported observation requires a source");
        }
        var calculation = calculateObservation(findIndex(indexId), request);
        jdbcTemplate.update("""
                INSERT INTO public.reference_index_observations
                    (id, index_id, origin, reference_date, publication_date, value, daily_variation,
                     period_business_days, source, created_at, updated_at)
                VALUES (?, ?, 'IMPORTED', ?, ?, ?, ?, ?, ?, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
                ON CONFLICT (index_id, reference_date) WHERE origin = 'IMPORTED'
                DO UPDATE SET publication_date = EXCLUDED.publication_date, value = EXCLUDED.value,
                    daily_variation = EXCLUDED.daily_variation, period_business_days = EXCLUDED.period_business_days,
                    source = EXCLUDED.source, updated_at = CURRENT_TIMESTAMP
                """, UuidCreator.getTimeOrderedEpoch(), indexId, request.referenceDate(), request.publicationDate(),
                request.value(), calculation.dailyVariation(), calculation.periodBusinessDays(),
                normalizeSource(request.source()));
    }

    private ReferenceIndexObservationResponse findVisibleObservation(UUID indexId, UUID userId, UUID id) {
        return jdbcTemplate.query("SELECT " + OBSERVATION_COLUMNS + """
                FROM public.reference_index_observations
                WHERE id = ? AND index_id = ?
                  AND (origin = 'IMPORTED' OR (origin = 'MANUAL' AND user_id = ?))
                """, (rs, row) -> mapObservation(rs), id, indexId, userId).stream().findFirst()
                .orElseThrow(() -> new org.springframework.web.server.ResponseStatusException(
                        org.springframework.http.HttpStatus.NOT_FOUND, "Observation not found"));
    }

    private void requireManualObservation(UUID indexId, UUID userId, UUID id) {
        if (!"MANUAL".equals(findVisibleObservation(indexId, userId, id).origin())) {
            throw new org.springframework.web.server.ResponseStatusException(
                    org.springframework.http.HttpStatus.CONFLICT, "Imported observations cannot be edited manually");
        }
    }

    private record Calculation(BigDecimal dailyVariation, Integer periodBusinessDays) {}

    private Calculation calculateObservation(ReferenceIndexResponse index, CreateReferenceIndexObservationRequest request) {
        if (request.publicationDate() == null || request.publicationDate().isBefore(request.referenceDate())) {
            throw new IllegalArgumentException("Publication date cannot precede the reference date");
        }
        if ("MONTHLY".equals(index.periodicity()) && request.referenceDate().getDayOfMonth() != 1) {
            throw new IllegalArgumentException("Monthly index reference dates must be the first day of the reference month");
        }
        if (index.referencePreviousMonth()
                && request.publicationDate().isBefore(request.referenceDate().plusMonths(1))) {
            throw new IllegalArgumentException("This index must be published in the month after its reference month");
        }
        BigDecimal dailyVariation;
        Integer periodBusinessDays = request.periodBusinessDays();
        if ("ANNUALIZED_RATE".equals(index.rateBasis())) {
            if (!"DAILY".equals(index.periodicity()) || periodBusinessDays != null) {
                throw new IllegalArgumentException("Annualized rates require daily observations and no period-day count");
            }
            dailyVariation = calculateDailyEquivalent(request.value(), 252);
        } else if ("DAILY".equals(index.periodicity())) {
            if (periodBusinessDays != null) {
                throw new IllegalArgumentException("Period business days only apply to monthly index observations");
            }
            dailyVariation = request.value().setScale(16, RoundingMode.HALF_UP);
        } else {
            if (request.referenceDate().getDayOfMonth() != 1) {
                throw new IllegalArgumentException("Monthly index reference dates must be the first day of the reference month");
            }
            if (periodBusinessDays == null || periodBusinessDays < 1 || periodBusinessDays > 31) {
                throw new IllegalArgumentException(
                        "Monthly observations require the number of business days in the reference period");
            }
            dailyVariation = calculateDailyEquivalent(request.value(), periodBusinessDays);
        }

        return new Calculation(dailyVariation, periodBusinessDays);
    }

    static BigDecimal calculateDailyEquivalent(BigDecimal periodRate, int periodBusinessDays) {
        if (periodRate == null || periodRate.compareTo(BigDecimal.ONE.negate()) <= 0) {
            throw new IllegalArgumentException("Index variation must be greater than -100%");
        }
        if (periodBusinessDays < 1 || periodBusinessDays > 252) {
            throw new IllegalArgumentException("Rate conversion period must be between 1 and 252 business days");
        }
        BigDecimal grossFactor = BigDecimal.ONE.add(periodRate, ROOT_CONTEXT);
        BigDecimal guess = BigDecimal.valueOf(
                Math.pow(grossFactor.doubleValue(), 1.0d / periodBusinessDays));
        BigDecimal divisor = BigDecimal.valueOf(periodBusinessDays);
        for (int iteration = 0; iteration < 50; iteration++) {
            BigDecimal powered = guess.pow(periodBusinessDays - 1, ROOT_CONTEXT);
            BigDecimal next = guess.multiply(BigDecimal.valueOf(periodBusinessDays - 1), ROOT_CONTEXT)
                    .add(grossFactor.divide(powered, ROOT_CONTEXT), ROOT_CONTEXT)
                    .divide(divisor, ROOT_CONTEXT);
            if (next.subtract(guess).abs().compareTo(new BigDecimal("1E-30")) < 0) {
                guess = next;
                break;
            }
            guess = next;
        }
        return guess.subtract(BigDecimal.ONE).setScale(16, RoundingMode.HALF_UP);
    }

    private ReferenceIndexResponse findIndex(UUID id) {
        return jdbcTemplate.queryForObject("""
                SELECT id, code, name, periodicity, rate_basis, reference_previous_month, active, source, created_at
                FROM public.reference_indices WHERE id = ?
                """, (rs, row) -> mapIndex(rs), id);
    }

    private void requireIndex(UUID id) {
        if (!Boolean.TRUE.equals(jdbcTemplate.queryForObject(
                "SELECT EXISTS (SELECT 1 FROM public.reference_indices WHERE id = ?)",
                Boolean.class, id))) {
            throw new IllegalArgumentException("Reference index was not found");
        }
    }

    private String normalizeSource(String source) {
        return source == null || source.isBlank() ? "MANUAL" : source.trim();
    }

    private ReferenceIndexResponse mapIndex(ResultSet rs) throws SQLException {
        return new ReferenceIndexResponse(
                rs.getObject("id", UUID.class), rs.getString("code"), rs.getString("name"),
                rs.getString("periodicity"), rs.getString("rate_basis"), rs.getBoolean("reference_previous_month"),
                rs.getBoolean("active"), rs.getString("source"), rs.getTimestamp("created_at").toInstant());
    }

    private ReferenceIndexObservationResponse mapObservation(ResultSet rs) throws SQLException {
        return new ReferenceIndexObservationResponse(
                rs.getObject("id", UUID.class), rs.getObject("index_id", UUID.class),
                rs.getObject("reference_date", java.time.LocalDate.class),
                rs.getObject("publication_date", java.time.LocalDate.class),
                rs.getBigDecimal("value"), rs.getBigDecimal("daily_variation"),
                rs.getObject("period_business_days") == null ? null
                        : ((Number) rs.getObject("period_business_days")).intValue(), rs.getString("source"),
                rs.getTimestamp("created_at").toInstant(), rs.getString("origin"),
                rs.getTimestamp("updated_at").toInstant());
    }
}
