package com.bracco.ledgerflow.marketdata.domain;

import com.bracco.ledgerflow.marketdata.outbox.MarketDataOutboxService;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.transaction.annotation.Transactional;

@Service
public class MarketDataImportRunService {
    private final MarketDataImportRunRepository runs;
    private final MarketDataProviderRepository providers;
    private final MarketDataOutboxService outbox;
    private final JdbcTemplate jdbc;

    public MarketDataImportRunService(MarketDataImportRunRepository runs,
            MarketDataProviderRepository providers, MarketDataOutboxService outbox, JdbcTemplate jdbc) {
        this.runs = runs;
        this.providers = providers;
        this.outbox = outbox;
        this.jdbc = jdbc;
    }

    @Transactional
    public UUID start(String providerCode, String importType, Map<String, Object> parameters, String requestedBy) {
        var provider = providers.findById(providerCode)
                .orElseThrow(() -> new IllegalArgumentException("Unknown market-data provider: " + providerCode));
        if (!provider.isEnabled()) {
            throw new IllegalStateException("Market-data provider is disabled: " + providerCode);
        }
        return runs.save(new MarketDataImportRun(providerCode, importType, parameters, requestedBy)).getId();
    }

    @Transactional
    public void progress(UUID runId, long received, long inserted, long updated, long skipped, long failed) {
        requireRun(runId).updateProgress(received, inserted, updated, skipped, failed);
    }

    @Transactional
    public void complete(UUID runId, long received, long inserted, long updated, long skipped, long failed) {
        complete(runId, received, inserted, updated, skipped, failed, null);
    }

    @Transactional
    public void complete(UUID runId, long received, long inserted, long updated, long skipped, long failed,
            String failureSummary) {
        MarketDataImportRun run = requireRun(runId);
        run.complete(received, inserted, updated, skipped, failed, failureSummary);
        runs.saveAndFlush(run);
        outbox.record("market.data.import.completed", "MarketDataImportRun", runId.toString(), Map.of(
                "providerCode", run.getProviderCode(),
                "importType", run.getImportType(),
                "status", run.getStatus(),
                "recordsReceived", run.getRecordsReceived(),
                "recordsInserted", run.getRecordsInserted(),
                "recordsUpdated", run.getRecordsUpdated(),
                "recordsSkipped", run.getRecordsSkipped(),
                "recordsFailed", run.getRecordsFailed(),
                "errorSummary", run.getErrorSummary() == null ? "" : run.getErrorSummary()));
    }

    @Transactional
    public void fail(UUID runId, String errorSummary) {
        MarketDataImportRun run = requireRun(runId);
        if (!"RUNNING".equals(run.getStatus())) return;
        run.fail(errorSummary);
        runs.saveAndFlush(run);
        outbox.record("market.data.import.failed", "MarketDataImportRun", runId.toString(), Map.of(
                "providerCode", run.getProviderCode(),
                "importType", run.getImportType(),
                "status", run.getStatus(),
                "errorSummary", run.getErrorSummary() == null ? "Unknown import failure" : run.getErrorSummary()));
    }

    @Scheduled(fixedDelayString = "${app.market-data.import-stale-check-ms:60000}")
    public void failStaleRuns() {
        int failed = jdbc.update("""
                UPDATE market_data_import_runs
                   SET status='FAILED', finished_at=CURRENT_TIMESTAMP,
                       error_summary='Import heartbeat expired; execution was marked failed automatically.'
                 WHERE status='RUNNING'
                   AND COALESCE(last_heartbeat_at, started_at) < CURRENT_TIMESTAMP - INTERVAL '10 minutes'
                """);
        if (failed > 0) {
            org.slf4j.LoggerFactory.getLogger(MarketDataImportRunService.class)
                    .warn("Marked {} abandoned Market Data import run(s) as FAILED", failed);
        }
    }

    private MarketDataImportRun requireRun(UUID id) {
        return runs.findById(id).orElseThrow(() -> new IllegalArgumentException("Unknown import run: " + id));
    }
}
