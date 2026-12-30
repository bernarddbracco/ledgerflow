package com.bracco.ledgerflow.marketdata.provider.bcb;

import com.bracco.ledgerflow.marketdata.domain.MarketDataImportRunService;
import com.bracco.ledgerflow.marketdata.domain.MarketDataIndicatorImportService;
import com.bracco.ledgerflow.marketdata.domain.MarketDataIndicatorImportService.ImportOutcome;
import java.math.BigDecimal;
import java.net.URI;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.JsonNode;

/**
 * Imports observed BCB SGS economic series through the new public OData API.
 * Property names are configurable because the SGS OData schema is versioned
 * independently from the service implementation.
 */
@Service
public class BcbSgsODataAdapter {

    private static final Logger log = LoggerFactory.getLogger(BcbSgsODataAdapter.class);
    private static final String PROVIDER = "BCB_SGS";
    private static final DateTimeFormatter BRAZILIAN_DATE = DateTimeFormatter.ofPattern("dd/MM/uuuu");

    private static final List<SeriesDefinition> SERIES = List.of(
            new SeriesDefinition("4389", "BR:BCB:CDI_ANNUALIZED", "Taxa de juros - CDI anualizada base 252",
                    "% a.a.", "DAILY", LocalDate.of(1986, 3, 6)),
            new SeriesDefinition("433", "BR:BCB:IPCA_MONTHLY", "Índice nacional de preços ao consumidor-amplo (IPCA)",
                    "% a.m.", "MONTHLY", LocalDate.of(1980, 1, 1)));

    private final RestClient client;
    private final MarketDataIndicatorImportService indicators;
    private final MarketDataImportRunService importRuns;
    private final String baseUrl;
    private final String seriesCodeField;
    private final String referenceDateField;
    private final String valueField;
    private final int pageSize;

    public BcbSgsODataAdapter(
            MarketDataIndicatorImportService indicators,
            MarketDataImportRunService importRuns,
            @Value("${app.market-data.bcb-sgs.base-url:https://www3.bcb.gov.br/sgspub/rest/odata}") String baseUrl,
            @Value("${app.market-data.bcb-sgs.series-code-field:CodigoSerie}") String seriesCodeField,
            @Value("${app.market-data.bcb-sgs.reference-date-field:Data}") String referenceDateField,
            @Value("${app.market-data.bcb-sgs.value-field:Valor}") String valueField,
            @Value("${app.market-data.bcb-sgs.page-size:1000}") int pageSize) {
        var factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(15));
        factory.setReadTimeout(Duration.ofSeconds(90));
        this.client = RestClient.builder().requestFactory(factory).build();
        this.indicators = indicators;
        this.importRuns = importRuns;
        this.baseUrl = baseUrl.replaceAll("/+$", "");
        this.seriesCodeField = seriesCodeField;
        this.referenceDateField = referenceDateField;
        this.valueField = valueField;
        this.pageSize = Math.max(100, Math.min(pageSize, 5000));
    }

    public BcbSgsImportResult importRecent(int lookbackDays, String requestedBy) {
        if (lookbackDays < 1 || lookbackDays > 3650) {
            throw new IllegalArgumentException("BCB SGS lookback must be between 1 and 3650 days");
        }
        LocalDate from = LocalDate.now().minusDays(lookbackDays);
        return importSeries(from, requestedBy, "SGS_ODATA_RECENT");
    }

    public BcbSgsImportResult importHistory(String requestedBy) {
        return importSeries(SERIES.stream().map(SeriesDefinition::startDate).min(LocalDate::compareTo).orElseThrow(),
                requestedBy, "SGS_ODATA_HISTORY");
    }

    private BcbSgsImportResult importSeries(LocalDate from, String requestedBy, String importType) {
        UUID runId = importRuns.start(PROVIDER, importType,
                Map.of("from", from.toString(), "seriesCodes", "4389,433", "api", "SGS OData"),
                requestedBy);
        long received = 0, inserted = 0, updated = 0, skipped = 0, failed = 0;
        for (SeriesDefinition series : SERIES) {
            try {
                LocalDate seriesFrom = from.isBefore(series.startDate()) ? series.startDate() : from;
                List<JsonNode> records = fetchSeries(series.code(), seriesFrom);
                received += records.size();
                Instant observedAt = Instant.now();
                for (int recordIndex = 0; recordIndex < records.size(); recordIndex++) {
                    JsonNode record = records.get(recordIndex);
                    if ((recordIndex + 1) % 250 == 0) {
                        importRuns.progress(runId, received, inserted, updated, skipped, failed);
                    }
                    try {
                        LocalDate referenceDate = parseDate(record.path(referenceDateField).asString(""));
                        if (referenceDate.isAfter(LocalDate.now())) {
                            skipped++;
                            continue;
                        }
                        BigDecimal value = parseDecimal(record.path(valueField));
                        if (value == null) {
                            skipped++;
                            continue;
                        }
                        ImportOutcome outcome = indicators.importObservation(
                                PROVIDER, series.canonicalCode(), series.name(), series.unit(), series.periodicity(),
                                series.code(), referenceDate, value,
                                "BCB SGS OData series " + series.code(), observedAt);
                        switch (outcome) {
                            case CREATED -> inserted++;
                            case UPDATED -> updated++;
                            case UNCHANGED -> skipped++;
                        }
                    } catch (RuntimeException exception) {
                        failed++;
                        log.warn("BCB SGS record failed: series={}, record={}", series.code(), record, exception);
                    }
                }
                importRuns.progress(runId, received, inserted, updated, skipped, failed);
                log.info("BCB SGS series imported: code={}, records={}, from={}", series.code(), records.size(), seriesFrom);
            } catch (RuntimeException exception) {
                failed++;
                log.error("BCB SGS series request failed; continuing with the next independent series: {}",
                        series.code(), exception);
            }
        }
        importRuns.complete(runId, received, inserted, updated, skipped, failed);
        return new BcbSgsImportResult(runId, received, inserted, updated, skipped, failed);
    }

    private List<JsonNode> fetchSeries(String code, LocalDate from) {
        String filter = seriesCodeField + " eq " + code + " and "
                + referenceDateField + " ge " + from + " and "
                + referenceDateField + " le " + LocalDate.now();
        URI next = URI.create(baseUrl + "/Valores?$format=json&$top=" + pageSize
                + "&$orderby=" + referenceDateField + "%20desc"
                + "&$filter=" + org.springframework.web.util.UriUtils.encodeQueryParam(filter, java.nio.charset.StandardCharsets.UTF_8));
        java.util.ArrayList<JsonNode> records = new java.util.ArrayList<>();
        int pages = 0;
        boolean reachedOlderObservations = false;
        while (next != null && !reachedOlderObservations) {
            if (++pages > 25) throw new IllegalStateException(
                    "BCB SGS OData pagination exceeded 25 pages for a 90-day incremental import");
            JsonNode response = client.get().uri(next).retrieve().body(JsonNode.class);
            if (response == null || !response.path("value").isArray()) {
                throw new IllegalStateException("BCB SGS OData returned an unexpected Values payload");
            }
            for (JsonNode record : response.path("value")) {
                LocalDate referenceDate = parseDate(record.path(referenceDateField).asString(""));
                if (referenceDate.isBefore(from)) {
                    reachedOlderObservations = true;
                    break;
                }
                records.add(record);
            }
            String nextLink = response.path("@odata.nextLink").asString("");
            if (nextLink.isBlank() || reachedOlderObservations) {
                next = null;
            } else {
                URI candidate = URI.create(nextLink);
                if (!"https".equalsIgnoreCase(candidate.getScheme())
                        || !"www3.bcb.gov.br".equalsIgnoreCase(candidate.getHost())) {
                    throw new IllegalStateException("Unexpected host in BCB SGS OData nextLink");
                }
                next = candidate;
            }
        }
        return records;
    }

    private LocalDate parseDate(String raw) {
        if (raw == null || raw.isBlank()) throw new IllegalArgumentException("BCB SGS observation date is missing");
        try {
            if (raw.contains("T")) return LocalDate.parse(raw.substring(0, 10));
            if (raw.contains("/")) return LocalDate.parse(raw, BRAZILIAN_DATE);
            return LocalDate.parse(raw);
        } catch (DateTimeParseException exception) {
            throw new IllegalArgumentException("Invalid BCB SGS observation date: " + raw, exception);
        }
    }

    private BigDecimal parseDecimal(JsonNode raw) {
        if (raw == null || raw.isNull()) return null;
        if (raw.isNumber()) return new BigDecimal(raw.toString());
        String text = raw.asString("");
        if (text.isBlank()) return null;
        return new BigDecimal(text.trim().replace(",", "."));
    }

    private record SeriesDefinition(String code, String canonicalCode, String name,
            String unit, String periodicity, LocalDate startDate) {}

    public record BcbSgsImportResult(UUID runId, long recordsReceived, long recordsInserted,
            long recordsUpdated, long recordsSkipped, long recordsFailed) {}
}
