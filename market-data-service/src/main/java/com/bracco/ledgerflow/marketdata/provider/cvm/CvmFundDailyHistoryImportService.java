package com.bracco.ledgerflow.marketdata.provider.cvm;

import com.bracco.ledgerflow.marketdata.domain.MarketDataImportRunService;
import java.net.URI;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.jdbc.core.BatchPreparedStatementSetter;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.JsonNode;

/** Imports every monthly CVM Informe Diário ZIP into a lossless, date-keyed history table. */
@Service
public class CvmFundDailyHistoryImportService {

    private static final Logger log = LoggerFactory.getLogger(CvmFundDailyHistoryImportService.class);
    private static final String DEFAULT_METADATA_URL =
            "https://dados.cvm.gov.br/api/3/action/package_show?id=fi-doc-inf_diario";
    private static final DateTimeFormatter RESOURCE_MONTH = DateTimeFormatter.ofPattern("uuuuMM");

    private final RestClient client;
    private final CvmDailyZipParser parser;
    private final JdbcTemplate jdbc;
    private final MarketDataImportRunService importRuns;
    private final String metadataUrl;

    public CvmFundDailyHistoryImportService(CvmDailyZipParser parser, JdbcTemplate jdbc,
            MarketDataImportRunService importRuns,
            @Value("${app.market-data.cvm.metadata-url:" + DEFAULT_METADATA_URL + "}") String metadataUrl) {
        var factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(15));
        factory.setReadTimeout(Duration.ofSeconds(180));
        this.client = RestClient.builder().requestFactory(factory).build();
        this.parser = parser;
        this.jdbc = jdbc;
        this.importRuns = importRuns;
        this.metadataUrl = metadataUrl;
    }

    public HistoryImportResult importFullHistory(String requestedBy) {
        return importHistory(requestedBy, true);
    }

    public HistoryImportResult importRecentHistory(String requestedBy) {
        return importHistory(requestedBy, false);
    }

    private HistoryImportResult importHistory(String requestedBy, boolean allAvailable) {
        UUID runId = importRuns.start("CVM", allAvailable ? "FUND_DAILY_HISTORY" : "FUND_DAILY_HISTORY_RECENT",
                Map.of("dataset", "fi-doc-inf_diario",
                        "scope", allAvailable ? "all_available_monthly_resources" : "latest_two_months"),
                requestedBy);
        long received = 0;
        long insertedOrUpdated = 0;
        long failed = 0;
        try {
            List<CvmDailyResource> resources = allResources();
            if (!allAvailable) {
                resources = resources.stream().sorted(Comparator.comparing(CvmDailyResource::month).reversed())
                        .limit(2).sorted(Comparator.comparing(CvmDailyResource::month)).toList();
            }
            if (resources.isEmpty()) throw new IllegalStateException("CVM has no monthly Informe Diário ZIP resources");
            for (CvmDailyResource resource : resources) {
                try {
                    byte[] zip = client.get().uri(resource.url()).retrieve().body(byte[].class);
                    if (zip == null || zip.length == 0) throw new IllegalStateException("Empty CVM ZIP: " + resource.url());
                    List<CvmDailyFundQuote> observations = parser.parseAllDays(zip);
                    received += observations.size();
                    upsert(observations, resource, runId, insertedOrUpdated, received, failed);
                    insertedOrUpdated += observations.size();
                    importRuns.progress(runId, received, insertedOrUpdated, 0, 0, failed);
                    log.info("CVM daily history month imported: month={}, observations={}",
                            resource.month(), observations.size());
                } catch (RuntimeException exception) {
                    failed++;
                    log.error("CVM historical month import failed: {}", resource.url(), exception);
                    importRuns.progress(runId, received, insertedOrUpdated, 0, 0, failed);
                }
            }
            String summary = failed == 0 ? null : failed + " monthly resource(s) failed; inspect import logs and rerun.";
            importRuns.complete(runId, received, insertedOrUpdated, 0, 0, failed, summary);
            return new HistoryImportResult(runId, resources.size(), received, insertedOrUpdated, failed);
        } catch (RuntimeException exception) {
            importRuns.fail(runId, exception.getMessage());
            throw exception;
        }
    }

    private List<CvmDailyResource> allResources() {
        JsonNode metadata = client.get().uri(metadataUrl).retrieve().body(JsonNode.class);
        if (metadata == null || !metadata.path("success").asBoolean()) {
            throw new IllegalStateException("CVM did not return valid Informe Diário metadata");
        }
        JsonNode resources = metadata.path("result").path("resources");
        if (!resources.isArray()) throw new IllegalStateException("CVM Informe Diário dataset has no resources");
        List<CvmDailyResource> result = new ArrayList<>();
        for (JsonNode resource : resources) {
            if (!"ZIP".equalsIgnoreCase(resource.path("format").asString(""))) continue;
            String url = resource.path("url").asString("");
            if (url.isBlank()) continue;
            URI uri = URI.create(url);
            if (!"https".equalsIgnoreCase(uri.getScheme()) || !"dados.cvm.gov.br".equalsIgnoreCase(uri.getHost())) {
                throw new IllegalStateException("Unexpected host in CVM daily resource URL");
            }
            String filename = uri.getPath().substring(uri.getPath().lastIndexOf('/') + 1);
            if (!filename.matches("inf_diario_fi_\\d{6}\\.zip")) continue;
            YearMonth month = YearMonth.parse(filename.substring("inf_diario_fi_".length()), RESOURCE_MONTH);
            String modified = resource.path("last_modified").asString("");
            Instant lastModified = modified.isBlank() ? Instant.now() : parseTimestamp(modified);
            result.add(new CvmDailyResource(url, month, lastModified));
        }
        return result.stream().sorted(Comparator.comparing(CvmDailyResource::month)).toList();
    }

    private void upsert(List<CvmDailyFundQuote> rows, CvmDailyResource resource,
            UUID runId, long insertedBefore, long received, long failed) {
        String sql = """
                INSERT INTO cvm_fund_daily_observations
                (entity_type, entity_key, cnpj_fundo, cnpj_classe, id_subclasse, reference_date,
                 nav, net_assets, daily_subscriptions, daily_redemptions, shareholder_count,
                 source_resource_url, source_updated_at, imported_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, CURRENT_TIMESTAMP)
                ON CONFLICT (entity_key, reference_date) DO UPDATE SET
                  cnpj_fundo=EXCLUDED.cnpj_fundo, cnpj_classe=EXCLUDED.cnpj_classe,
                  id_subclasse=EXCLUDED.id_subclasse, nav=EXCLUDED.nav, net_assets=EXCLUDED.net_assets,
                  daily_subscriptions=EXCLUDED.daily_subscriptions, daily_redemptions=EXCLUDED.daily_redemptions,
                  shareholder_count=EXCLUDED.shareholder_count,
                  source_resource_url=EXCLUDED.source_resource_url,
                  source_updated_at=EXCLUDED.source_updated_at, imported_at=CURRENT_TIMESTAMP
                """;
        final int batchSize = 1000;
        for (int start = 0; start < rows.size(); start += batchSize) {
            List<CvmDailyFundQuote> chunk = rows.subList(start, Math.min(start + batchSize, rows.size()));
            jdbc.batchUpdate(sql, new BatchPreparedStatementSetter() {
                @Override public void setValues(java.sql.PreparedStatement ps, int i)
                        throws java.sql.SQLException {
                    CvmDailyFundQuote row = chunk.get(i);
                    String cnpjFund = blankToNull(row.fundCnpj());
                    String cnpjClass = row.classLevel() ? row.cnpj() : null;
                    String subclass = blankToNull(row.subclassId());
                    ps.setString(1, row.entityType());
                    ps.setString(2, entityKey(row));
                    ps.setString(3, cnpjFund);
                    ps.setString(4, cnpjClass);
                    ps.setString(5, subclass);
                    ps.setObject(6, row.referenceDate());
                    ps.setBigDecimal(7, row.nav());
                    ps.setBigDecimal(8, row.netAssets());
                    ps.setBigDecimal(9, row.dailySubscriptions());
                    ps.setBigDecimal(10, row.dailyRedemptions());
                    if (row.shareholderCount() == null) ps.setNull(11, java.sql.Types.BIGINT);
                    else ps.setLong(11, row.shareholderCount());
                    ps.setString(12, resource.url());
                    ps.setTimestamp(13, java.sql.Timestamp.from(resource.lastModified()));
                }
                @Override public int getBatchSize() { return chunk.size(); }
            });
            importRuns.progress(runId, received, insertedBefore + Math.min(start + chunk.size(), rows.size()), 0, 0, failed);
        }
    }

    private String entityKey(CvmDailyFundQuote row) {
        return switch (row.entityType()) {
            case "SUBCLASS" -> "BR:CVM:SUBCLASS:" + row.fundCnpj() + ":" + row.cnpj() + ":" + row.subclassId();
            case "CLASS" -> "BR:CVM:CLASS:" + row.fundCnpj() + ":" + row.cnpj();
            default -> "BR:CVM:FUND:" + row.cnpj();
        };
    }

    private String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value;
    }

    private Instant parseTimestamp(String value) {
        try { return Instant.parse(value); }
        catch (RuntimeException ignored) {
            return java.time.LocalDateTime.parse(value, DateTimeFormatter.ISO_LOCAL_DATE_TIME)
                    .toInstant(ZoneOffset.UTC);
        }
    }

    private record CvmDailyResource(String url, YearMonth month, Instant lastModified) {}
    public record HistoryImportResult(UUID runId, int monthsProcessed, long observationsReceived,
            long observationsUpserted, long monthsFailed) {}
}
