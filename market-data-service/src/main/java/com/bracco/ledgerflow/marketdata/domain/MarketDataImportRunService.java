package com.bracco.ledgerflow.marketdata.domain;

import com.bracco.ledgerflow.marketdata.outbox.MarketDataOutboxService;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class MarketDataImportRunService {
    private final MarketDataImportRunRepository runs;
    private final MarketDataProviderRepository providers;
    private final MarketDataOutboxService outbox;

    public MarketDataImportRunService(MarketDataImportRunRepository runs,
            MarketDataProviderRepository providers, MarketDataOutboxService outbox) {
        this.runs = runs;
        this.providers = providers;
        this.outbox = outbox;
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
        // Flush the terminal import state before writing its audit event. This makes
        // the persisted error summary observable immediately and keeps both writes
        // inside the same transaction.
        runs.saveAndFlush(run);
        if (run.getErrorSummary() != null) {
            int affectedRows = runs.updateErrorSummary(runId, run.getErrorSummary());
            if (affectedRows != 1) {
                throw new IllegalStateException("Could not persist import failure summary for run: " + runId);
            }
        }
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

    private MarketDataImportRun requireRun(UUID id) {
        return runs.findById(id).orElseThrow(() -> new IllegalArgumentException("Unknown import run: " + id));
    }
}
