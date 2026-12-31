package com.bracco.ledgerflow.portfolio.history;

import com.bracco.ledgerflow.portfolio.ValuationPriceSelection;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/** Read-only historical adapter for official/licensed and owner-specific manual prices. */
@Repository
public class HistoricalPriceSourceRepository {
    private static final ZoneId MARKET_ZONE = ZoneId.of("America/Sao_Paulo");

    private final JdbcTemplate jdbcTemplate;

    public HistoricalPriceSourceRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    /**
     * Loads all eligible price observations for instruments ever represented by
     * a lot in this owner-scoped portfolio. The engine applies the requested
     * preference policy independently at each historical date.
     */
    public List<HistoricalPriceObservation> loadPriceObservations(
            UUID ownerId, UUID portfolioId, LocalDate throughDate,
            ValuationPriceSelection.Policy policy) {
        Objects.requireNonNull(ownerId, "Owner id is required");
        Objects.requireNonNull(portfolioId, "Portfolio id is required");
        Objects.requireNonNull(throughDate, "Through date is required");
        Objects.requireNonNull(policy, "Price policy is required");

        List<HistoricalPriceObservation> result = new ArrayList<>();
        if (policy != ValuationPriceSelection.Policy.PERSONAL_ONLY) {
            result.addAll(jdbcTemplate.query("""
                    SELECT p.id, p.instrument_id, p.effective_at, p.price, p.currency,
                           p.source, p.origin, p.price_type, p.recorded_at
                      FROM public.instrument_prices p
                     WHERE p.status = 'ACTIVE'
                       AND p.origin IN ('OFFICIAL_PROVIDER', 'LICENSED_PROVIDER')
                       AND p.effective_at <= ?
                       AND p.instrument_id IN (
                           SELECT DISTINCT l.instrument_id
                             FROM public.investment_lots l
                            WHERE l.owner_id = ? AND l.portfolio_id = ?
                       )
                     ORDER BY p.instrument_id, p.effective_at, p.recorded_at, p.id
                    """, (rs, rowNumber) -> {
                var effectiveAt = rs.getTimestamp("effective_at").toInstant();
                return new HistoricalPriceObservation(
                        rs.getObject("id", UUID.class),
                        rs.getObject("instrument_id", UUID.class),
                        effectiveAt.atZone(MARKET_ZONE).toLocalDate(),
                        rs.getBigDecimal("price"),
                        rs.getString("currency"),
                        rs.getString("origin") + "/" + rs.getString("source")
                                + "/" + rs.getString("price_type"),
                        HistoricalPriceObservation.SourceType.OFFICIAL,
                        effectiveAt,
                        rs.getTimestamp("recorded_at").toInstant());
            }, throughDate.plusDays(1).atStartOfDay(MARKET_ZONE).toInstant().minusNanos(1),
                    ownerId, portfolioId));
        }
        if (policy != ValuationPriceSelection.Policy.OFFICIAL_ONLY) {
            result.addAll(jdbcTemplate.query("""
                    SELECT p.id, p.instrument_id, p.reference_date, p.price, p.currency,
                           p.origin, p.recorded_at
                      FROM public.user_instrument_prices p
                     WHERE p.user_id = ?
                       AND p.price_type = 'MANUAL'
                       AND p.superseded_at IS NULL
                       AND p.reference_date <= ?
                       AND p.instrument_id IN (
                           SELECT DISTINCT l.instrument_id
                             FROM public.investment_lots l
                            WHERE l.owner_id = ? AND l.portfolio_id = ?
                       )
                     ORDER BY p.instrument_id, p.reference_date, p.recorded_at, p.id
                    """, (rs, rowNumber) -> {
                LocalDate referenceDate = rs.getObject("reference_date", LocalDate.class);
                return new HistoricalPriceObservation(
                        rs.getObject("id", UUID.class),
                        rs.getObject("instrument_id", UUID.class),
                        referenceDate,
                        rs.getBigDecimal("price"),
                        rs.getString("currency"),
                        "PERSONAL/" + rs.getString("origin"),
                        HistoricalPriceObservation.SourceType.PERSONAL,
                        referenceDate.atStartOfDay(MARKET_ZONE).toInstant(),
                        rs.getTimestamp("recorded_at").toInstant());
            }, ownerId, throughDate, ownerId, portfolioId));
        }
        return List.copyOf(result);
    }
}
