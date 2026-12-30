package com.bracco.ledgerflow.marketdata.provider.bls;

import com.bracco.ledgerflow.marketdata.domain.MarketDataImportRunService;
import com.bracco.ledgerflow.marketdata.domain.MarketDataIndicatorImportService;
import com.bracco.ledgerflow.marketdata.domain.MarketDataIndicatorImportService.ImportOutcome;
import java.math.BigDecimal;
import java.math.MathContext;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.JsonNode;

/** Imports the U.S. CPI-U all-items, not-seasonally-adjusted series from the public BLS API v1. */
@Service
public class BlsCpiMarketDataAdapter {

    private static final Logger log = LoggerFactory.getLogger(BlsCpiMarketDataAdapter.class);
    private static final String PROVIDER = "BLS_CPI";
    private static final String SERIES_ID = "CUUR0000SA0";
    private static final String SERIES_NAME =
            "Consumer Price Index for All Urban Consumers: All Items, U.S. City Average, Not Seasonally Adjusted";

    private final RestClient client;
    private final MarketDataIndicatorImportService indicators;
    private final MarketDataImportRunService importRuns;
    private final String endpoint;

    public BlsCpiMarketDataAdapter(
            MarketDataIndicatorImportService indicators,
            MarketDataImportRunService importRuns,
            @Value("${app.market-data.bls-cpi.endpoint:https://api.bls.gov/publicAPI/v1/timeseries/data/}") String endpoint) {
        var factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(15));
        factory.setReadTimeout(Duration.ofSeconds(90));
        this.client = RestClient.builder().requestFactory(factory).build();
        this.indicators = indicators;
        this.importRuns = importRuns;
        this.endpoint = endpoint;
    }

    public BlsCpiImportResult importLatestTenYears(String requestedBy) {
        int endYear = LocalDate.now().getYear();
        int startYear = endYear - 9;
        UUID runId = importRuns.start(PROVIDER, "CPI_U_MONTHLY",
                Map.of("seriesId", SERIES_ID, "startYear", Integer.toString(startYear),
                        "endYear", Integer.toString(endYear), "apiVersion", "1.0"),
                requestedBy);
        try {
            JsonNode response = client.post().uri(endpoint)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of("seriesid", List.of(SERIES_ID),
                            "startyear", Integer.toString(startYear),
                            "endyear", Integer.toString(endYear)))
                    .retrieve().body(JsonNode.class);
            if (response == null || !"REQUEST_SUCCEEDED".equals(response.path("status").asString(""))) {
                throw new IllegalStateException("BLS Public Data API did not return REQUEST_SUCCEEDED: "
                        + (response == null ? "empty response" : response.path("message").toString()));
            }
            JsonNode results = response.path("Results");
            JsonNode seriesCollection = results.isArray()
                    ? results.path(0).path("series")
                    : results.path("series");
            JsonNode series = seriesCollection.isArray() ? seriesCollection.path(0) : tools.jackson.databind.node.MissingNode.getInstance();
            if (!SERIES_ID.equals(series.path("seriesID").asString("")) || !series.path("data").isArray()) {
                throw new IllegalStateException("BLS response did not contain the expected CPI-U series. "
                        + "Results shape: " + results.getNodeType() + ", series shape: " + seriesCollection.getNodeType());
            }

            List<CpiIndexPoint> points = new ArrayList<>();
            for (JsonNode item : series.path("data")) {
                String period = item.path("period").asString("");
                if (!period.matches("M(0[1-9]|1[0-2])")) continue;
                String yearText = item.path("year").asString("");
                String valueText = item.path("value").asString("").trim();
                // BLS may return a dash for a monthly observation that is not published yet.
                // Ignore non-numeric values instead of failing the entire ten-year import.
                // Restrict provider values to a plain decimal representation before BigDecimal parsing.
                if (!yearText.matches("[0-9]{4}") || !valueText.matches("-?[0-9]+(\\.[0-9]+)?")) continue;
                int year = Integer.parseInt(yearText);
                int month = Integer.parseInt(period.substring(1));
                BigDecimal index;
                try {
                    index = new BigDecimal(valueText);
                } catch (NumberFormatException exception) {
                    log.debug("Skipping non-numeric BLS CPI value for {} {}: [{}]", yearText, period, valueText);
                    continue;
                }
                points.add(new CpiIndexPoint(LocalDate.of(year, month, 1), index));
            }
            points.sort(Comparator.comparing(CpiIndexPoint::referenceDate));
            if (points.size() < 2) throw new IllegalStateException("BLS CPI response contains fewer than two months");

            Instant observedAt = Instant.now();
            long inserted = 0, updated = 0, skipped = 0, failed = 0;
            for (int i = 1; i < points.size(); i++) {
                CpiIndexPoint previous = points.get(i - 1);
                CpiIndexPoint current = points.get(i);
                BigDecimal monthlyChange = current.index()
                        .divide(previous.index(), MathContext.DECIMAL128)
                        .subtract(BigDecimal.ONE)
                        .multiply(BigDecimal.valueOf(100));
                try {
                    ImportOutcome outcome = indicators.importObservation(
                            PROVIDER, "US:BLS:CPI_U_MONTHLY", SERIES_NAME,
                            "% m/m", "MONTHLY", SERIES_ID,
                            current.referenceDate(), monthlyChange,
                            "BLS CPI-U NSA monthly percentage change derived from CUUR0000SA0 index levels",
                            observedAt);
                    switch (outcome) {
                        case CREATED -> inserted++;
                        case UPDATED -> updated++;
                        case UNCHANGED -> skipped++;
                    }
                } catch (RuntimeException exception) {
                    failed++;
                    log.warn("BLS CPI observation failed for {}", current.referenceDate(), exception);
                }
                if (i % 12 == 0 || i == points.size() - 1) {
                    importRuns.progress(runId, i, inserted, updated, skipped, failed);
                }
            }
            importRuns.complete(runId, points.size() - 1L, inserted, updated, skipped, failed);
            return new BlsCpiImportResult(runId, points.size() - 1L, inserted, updated, skipped, failed);
        } catch (RuntimeException exception) {
            importRuns.fail(runId, exception.getMessage());
            throw exception;
        }
    }

    private record CpiIndexPoint(LocalDate referenceDate, BigDecimal index) {}

    public record BlsCpiImportResult(UUID runId, long recordsReceived, long recordsInserted,
            long recordsUpdated, long recordsSkipped, long recordsFailed) {}
}
