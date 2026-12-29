package com.bracco.ledgerflow.assistant;

import com.bracco.ledgerflow.portfolio.Portfolio;
import com.bracco.ledgerflow.portfolio.PortfolioRepository;
import com.bracco.ledgerflow.portfolio.PortfolioStatus;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;

/**
 * Builds a minimized, owner-scoped context from LedgerFlow's own projections.
 * Only aggregated financial facts are sent to the external model; personal
 * identifiers, account numbers and document contents are not included here.
 */
@Service
public class AssistantContextService {

    private static final ZoneId MARKET_ZONE = ZoneId.of("America/Sao_Paulo");

    private final PortfolioRepository portfolioRepository;
    private final JdbcTemplate jdbcTemplate;

    public AssistantContextService(PortfolioRepository portfolioRepository, JdbcTemplate jdbcTemplate) {
        this.portfolioRepository = portfolioRepository;
        this.jdbcTemplate = jdbcTemplate;
    }

    @Transactional(readOnly = true)
    public String buildContext(UUID ownerId, UUID requestedPortfolioId) {
        StringBuilder context = new StringBuilder();
        context.append("DATA CONTEXT FROM LEDGERFLOW (read-only, owner-authorized).\n");
        context.append("Current date: ").append(LocalDate.now(MARKET_ZONE)).append(".\n");
        context.append("DOCUMENT ANALYSIS: No financial statement or document text is attached or indexed for this request. Do not claim to have read any document.\n");

        List<Portfolio> activePortfolios = portfolioRepository.findAllByOwnerIdOrderByCreatedAtDesc(ownerId)
                .stream()
                .filter(portfolio -> portfolio.getStatus() == PortfolioStatus.ACTIVE)
                .toList();

        if (requestedPortfolioId != null) {
            Portfolio selected = portfolioRepository.findByIdAndOwnerId(requestedPortfolioId, ownerId)
                    .filter(portfolio -> portfolio.getStatus() == PortfolioStatus.ACTIVE)
                    .orElseThrow(() -> new ResponseStatusException(
                            HttpStatus.NOT_FOUND, "Carteira não encontrada ou indisponível."));
            appendPortfolioContext(context, selected, ownerId);
        } else if (activePortfolios.size() == 1) {
            appendPortfolioContext(context, activePortfolios.getFirst(), ownerId);
        } else if (activePortfolios.size() > 1) {
            context.append("The user has multiple active portfolios. No portfolio was selected. ")
                    .append("Ask which portfolio should be analyzed; do not combine or assume one.\n");
        } else {
            context.append("The user has no active portfolio registered. Do not claim to know their holdings.\n");
        }

        appendMarketIndicators(context);
        return context.toString();
    }

    private void appendPortfolioContext(StringBuilder context, Portfolio portfolio, UUID ownerId) {
        context.append("\nPORTFOLIO (selected by the authenticated owner):\n");

        List<ExposureRow> rows = jdbcTemplate.query("""
                SELECT instrument.asset_class,
                       pp.currency,
                       COALESCE(NULLIF(BTRIM(instrument.issuer), ''), 'Not informed') AS issuer,
                       SUM(pp.market_value) AS market_value,
                       SUM(pp.cost_basis) AS cost_basis,
                       COUNT(*) AS position_count,
                       COUNT(*) FILTER (WHERE pp.market_value IS NULL) AS unpriced_count,
                       MAX(pp.price_at) AS latest_price_at
                FROM public.portfolio_positions pp
                JOIN public.portfolios portfolio ON portfolio.id = pp.portfolio_id
                JOIN public.investment_instruments instrument ON instrument.id = pp.instrument_id
                WHERE portfolio.id = ?
                  AND portfolio.owner_id = ?
                  AND pp.quantity <> 0
                GROUP BY instrument.asset_class, pp.currency,
                         COALESCE(NULLIF(BTRIM(instrument.issuer), ''), 'Not informed')
                ORDER BY pp.currency, instrument.asset_class, issuer
                """, (rs, row) -> mapExposure(rs), portfolio.getId(), ownerId);

        if (rows.isEmpty()) {
            context.append("No open positions were found for this portfolio.\n");
            return;
        }

        Map<String, BigDecimal> marketValueByCurrency = new LinkedHashMap<>();
        Map<String, BigDecimal> costBasisByCurrency = new LinkedHashMap<>();
        Map<String, Long> unpricedByCurrency = new LinkedHashMap<>();
        Map<String, java.time.Instant> latestPriceAtByCurrency = new LinkedHashMap<>();
        for (ExposureRow row : rows) {
            if (row.marketValue() != null) {
                marketValueByCurrency.merge(row.currency(), row.marketValue(), BigDecimal::add);
            }
            if (row.costBasis() != null) {
                costBasisByCurrency.merge(row.currency(), row.costBasis(), BigDecimal::add);
            }
            if (row.latestPriceAt() != null) {
                latestPriceAtByCurrency.merge(row.currency(), row.latestPriceAt(),
                        (left, right) -> left.isAfter(right) ? left : right);
            }
            unpricedByCurrency.merge(row.currency(), row.unpricedCount(), Long::sum);
        }

        context.append("Valuation source: current Core position projection. Market value is only available ")
                .append("for positions with a recorded price; currencies must never be added together.\n");
        for (Map.Entry<String, BigDecimal> entry : marketValueByCurrency.entrySet()) {
            context.append("Priced market value (").append(entry.getKey()).append("): ")
                    .append(money(entry.getValue())).append(".\n");
        }
        for (Map.Entry<String, BigDecimal> entry : costBasisByCurrency.entrySet()) {
            context.append("Core recorded cost basis / short proceeds (").append(entry.getKey()).append("): ")
                    .append(money(entry.getValue())).append(". This is not market value.\n");
        }
        for (Map.Entry<String, java.time.Instant> entry : latestPriceAtByCurrency.entrySet()) {
            context.append("Latest included position price timestamp (").append(entry.getKey()).append("): ")
                    .append(entry.getValue()).append(".\n");
        }
        for (Map.Entry<String, Long> entry : unpricedByCurrency.entrySet()) {
            context.append("Unpriced open positions (").append(entry.getKey()).append("): ")
                    .append(entry.getValue()).append(". Their market value is excluded from concentration percentages.\n");
        }

        context.append("\nASSET-CLASS CONCENTRATION (percentage of priced market value, per currency):\n");
        Map<String, BigDecimal> classTotals = new LinkedHashMap<>();
        for (ExposureRow row : rows) {
            if (row.marketValue() != null) {
                classTotals.merge(row.currency() + "|" + row.assetClass(), row.marketValue(), BigDecimal::add);
            }
        }
        for (Map.Entry<String, BigDecimal> entry : classTotals.entrySet()) {
            String[] key = entry.getKey().split("\\|", 2);
            BigDecimal total = marketValueByCurrency.getOrDefault(key[0], BigDecimal.ZERO);
            context.append(key[0]).append(" / ").append(key[1]).append(": ")
                    .append(money(entry.getValue())).append(" (")
                    .append(percentage(entry.getValue(), total)).append("%).\n");
        }

        context.append("\nISSUER CONCENTRATION (issuer field from the instrument catalog; not necessarily custodian):\n");
        Map<String, BigDecimal> issuerTotals = new LinkedHashMap<>();
        for (ExposureRow row : rows) {
            if (row.marketValue() != null) {
                issuerTotals.merge(row.currency() + "|" + row.issuer(), row.marketValue(), BigDecimal::add);
            }
        }
        for (Map.Entry<String, BigDecimal> entry : issuerTotals.entrySet()) {
            String[] key = entry.getKey().split("\\|", 2);
            BigDecimal total = marketValueByCurrency.getOrDefault(key[0], BigDecimal.ZERO);
            context.append(key[0]).append(" / ").append(key[1]).append(": ")
                    .append(money(entry.getValue())).append(" (")
                    .append(percentage(entry.getValue(), total)).append("%).\n");
        }

        appendIndexerExposure(context, portfolio.getId(), ownerId);
    }

    private void appendIndexerExposure(StringBuilder context, UUID portfolioId, UUID ownerId) {
        List<IndexerRow> rows = jdbcTemplate.query("""
                SELECT COALESCE(NULLIF(UPPER(BTRIM(lot.indexer)), ''), 'NOT INFORMED') AS indexer,
                       instrument.currency,
                       SUM(lot.remaining_cost_basis) AS remaining_cost_basis,
                       SUM(lot.quantity_remaining) AS remaining_quantity,
                       COUNT(*) AS lot_count
                FROM public.investment_lots lot
                JOIN public.portfolios portfolio ON portfolio.id = lot.portfolio_id
                JOIN public.investment_instruments instrument ON instrument.id = lot.instrument_id
                WHERE portfolio.id = ?
                  AND portfolio.owner_id = ?
                  AND lot.owner_id = ?
                  AND lot.superseded_at IS NULL
                  AND lot.quantity_remaining > 0
                  AND instrument.asset_class = 'FIXED_INCOME'
                GROUP BY COALESCE(NULLIF(UPPER(BTRIM(lot.indexer)), ''), 'NOT INFORMED'),
                         instrument.currency
                ORDER BY instrument.currency, indexer
                """, (rs, row) -> new IndexerRow(
                        rs.getString("indexer"),
                        rs.getString("currency"),
                        rs.getBigDecimal("remaining_cost_basis"),
                        rs.getBigDecimal("remaining_quantity"),
                        rs.getLong("lot_count")),
                portfolioId, ownerId, ownerId);

        context.append("\nFIXED-INCOME INDEXER EXPOSURE (percentage of fixed-income residual cost basis, not market value):\n");
        if (rows.isEmpty()) {
            context.append("No active fixed-income lot indexer details are available.\n");
            return;
        }
        Map<String, BigDecimal> totalsByCurrency = new LinkedHashMap<>();
        for (IndexerRow row : rows) {
            if (row.remainingCostBasis() != null) {
                totalsByCurrency.merge(row.currency(), row.remainingCostBasis(), BigDecimal::add);
            }
        }
        for (IndexerRow row : rows) {
            BigDecimal total = totalsByCurrency.getOrDefault(row.currency(), BigDecimal.ZERO);
            context.append(row.currency()).append(" / ").append(row.indexer())
                    .append(": residual cost basis ").append(money(row.remainingCostBasis()))
                    .append(" (").append(percentage(row.remainingCostBasis(), total)).append("%)")
                    .append(", remaining quantity ").append(row.remainingQuantity().stripTrailingZeros().toPlainString())
                    .append(", lots ").append(row.lotCount()).append(".\n");
        }
    }

    private void appendMarketIndicators(StringBuilder context) {
        List<IndicatorRow> rows = jdbcTemplate.query("""
                SELECT canonical_code, indicator_name, reference_date, value, unit,
                       provider_code, observed_at
                FROM (
                    SELECT canonical_code, indicator_name, reference_date, value, unit,
                           provider_code, observed_at,
                           ROW_NUMBER() OVER (
                               PARTITION BY UPPER(canonical_code)
                               ORDER BY reference_date DESC, observed_at DESC
                           ) AS observation_rank
                    FROM public.market_data_indicator_observations
                    WHERE canonical_code IN ('BR:BCB:CDI_ANNUALIZED', 'BR:BCB:IPCA_MONTHLY')
                ) latest
                WHERE observation_rank <= 3
                ORDER BY canonical_code, reference_date DESC
                """, (rs, row) -> new IndicatorRow(
                        rs.getString("canonical_code"),
                        rs.getString("indicator_name"),
                        rs.getObject("reference_date", LocalDate.class),
                        rs.getBigDecimal("value"),
                        rs.getString("unit"),
                        rs.getString("provider_code"),
                        rs.getTimestamp("observed_at").toInstant()));

        context.append("\nMARKET INDICATORS FROM THE CORE MARKET-DATA PROJECTION:\n");
        if (rows.isEmpty()) {
            context.append("No CDI/IPCA observations are currently available in the local projection. ")
                    .append("Do not invent current rates or describe market events as verified.\n");
            return;
        }
        for (IndicatorRow row : rows) {
            context.append(row.canonicalCode()).append(" (").append(row.indicatorName()).append(")")
                    .append(" | reference date: ").append(row.referenceDate())
                    .append(" | value: ").append(row.value().toPlainString()).append(" ").append(row.unit())
                    .append(" | provider: ").append(row.providerCode())
                    .append(" | ingested at: ").append(row.observedAt()).append(".\n");
        }
        Map<String, List<IndicatorRow>> byIndicator = new LinkedHashMap<>();
        for (IndicatorRow row : rows) {
            byIndicator.computeIfAbsent(row.canonicalCode(), ignored -> new java.util.ArrayList<>()).add(row);
        }
        for (Map.Entry<String, List<IndicatorRow>> entry : byIndicator.entrySet()) {
            List<IndicatorRow> observations = entry.getValue();
            if (observations.size() >= 2) {
                BigDecimal change = observations.get(0).value().subtract(observations.get(1).value());
                context.append("Deterministic change between the two latest ").append(entry.getKey())
                        .append(" observations: ").append(change.setScale(4, RoundingMode.HALF_UP).toPlainString())
                        .append(" ").append(observations.get(0).unit()).append(".\n");
            }
        }

    }

    private ExposureRow mapExposure(ResultSet rs) throws SQLException {
        Timestamp priceAt = rs.getTimestamp("latest_price_at");
        return new ExposureRow(
                rs.getString("asset_class"),
                rs.getString("currency"),
                rs.getString("issuer"),
                rs.getBigDecimal("market_value"),
                rs.getBigDecimal("cost_basis"),
                rs.getLong("position_count"),
                rs.getLong("unpriced_count"),
                priceAt == null ? null : priceAt.toInstant());
    }

    private String money(BigDecimal value) {
        return value == null ? "unavailable" : value.setScale(2, RoundingMode.HALF_UP).toPlainString();
    }

    private String percentage(BigDecimal value, BigDecimal total) {
        if (value == null || total == null || total.signum() == 0) return "unavailable";
        return value.multiply(BigDecimal.valueOf(100))
                .divide(total, 2, RoundingMode.HALF_UP).toPlainString();
    }

    private record ExposureRow(
            String assetClass,
            String currency,
            String issuer,
            BigDecimal marketValue,
            BigDecimal costBasis,
            long positionCount,
            long unpricedCount,
            java.time.Instant latestPriceAt) {
    }

    private record IndexerRow(
            String indexer,
            String currency,
            BigDecimal remainingCostBasis,
            BigDecimal remainingQuantity,
            long lotCount) {
    }

    private record IndicatorRow(
            String canonicalCode,
            String indicatorName,
            LocalDate referenceDate,
            BigDecimal value,
            String unit,
            String providerCode,
            java.time.Instant observedAt) {
    }
}
