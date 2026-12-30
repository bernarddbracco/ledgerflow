package com.bracco.ledgerflow.marketdata.domain;

import com.bracco.ledgerflow.marketdata.outbox.MarketDataOutboxService;
import java.time.Duration;
import java.time.Instant;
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
        boolean authorizedCotahistFile = "B3_COTAHIST".equals(providerCode)
                && "AUTHORIZED_FILE_UPLOAD".equals(importType);
        if (!provider.isEnabled() && !authorizedCotahistFile) {
            throw new IllegalStateException("Market-data provider is disabled: " + providerCode);
        }
        return runs.save(new MarketDataImportRun(providerCode, importType, parameters, requestedBy)).getId();
    }

    @Transactional
    public void startUpload(UUID runId, String bucket, String objectName, String fileName,
            String contentType, long sizeBytes, String requestedBy) {
        var provider = providers.findById("B3_COTAHIST")
                .orElseThrow(() -> new IllegalArgumentException("Unknown market-data provider: B3_COTAHIST"));
        // B3_COTAHIST is intentionally disabled for automatic provider imports; an authorized file upload
        // is a separate, explicitly requested flow protected by the Market Data import token.
        MarketDataImportRun run = new MarketDataImportRun(runId, "B3_COTAHIST", "AUTHORIZED_FILE_UPLOAD",
                Map.of("format", fileName.toLowerCase(java.util.Locale.ROOT).endsWith(".zip") ? "ZIP" : "TXT"),
                requestedBy, "UPLOADING");
        run.configureUpload(bucket, objectName, fileName, contentType, sizeBytes);
        runs.save(run);
    }

    @Transactional
    public void expireStaleUploads(Duration maxAge) {
        Instant cutoff = Instant.now().minus(maxAge);
        for (MarketDataImportRun run : runs.findAllByStatusAndStartedAtBefore("UPLOADING", cutoff)) {
            run.fail("COTAHIST upload session expired before the file upload completed");
            outbox.record("market.data.import.failed", "MarketDataImportRun", run.getId().toString(), Map.of(
                    "providerCode", run.getProviderCode(),
                    "importType", run.getImportType(),
                    "status", run.getStatus(),
                    "errorSummary", run.getErrorSummary()));
        }
    }

    @Transactional
    public void queueUploaded(UUID runId, long generation, String crc32c, long actualSize, String actualContentType) {
        MarketDataImportRun run = requireRun(runId);
        run.markQueued(generation, crc32c, actualSize, actualContentType);
    }

    @Transactional
    public boolean claimForProcessing(UUID runId) {
        Instant now = Instant.now();
        return runs.claimForProcessing(runId, now, now.plus(Duration.ofMinutes(20))) > 0;
    }

    @Transactional
    public void releaseForRetry(UUID runId) {
        runs.releaseForRetry(runId);
    }

    @Transactional
    public void failFromDeadLetter(UUID runId, String summary) {
        MarketDataImportRun run = requireRun(runId);
        if (run.isTerminal()) return;
        run.fail(summary == null ? "Pub/Sub delivery attempts exhausted" : summary);
        outbox.record("market.data.import.failed", "MarketDataImportRun", runId.toString(), Map.of(
                "providerCode", run.getProviderCode(),
                "importType", run.getImportType(),
                "status", run.getStatus(),
                "errorSummary", run.getErrorSummary()));
    }

    @Transactional(readOnly = true)
    public MarketDataImportRun get(UUID runId) {
        return requireRun(runId);
    }

    @Transactional
    public void progress(UUID runId, long received, long inserted, long updated, long skipped, long failed) {
        requireRun(runId).updateProgress(received, inserted, updated, skipped, failed);
    }

    @Transactional
    public void complete(UUID runId, long received, long inserted, long updated, long skipped, long failed) {
        MarketDataImportRun run = requireRun(runId);
        run.complete(received, inserted, updated, skipped, failed);
        outbox.record("market.data.import.completed", "MarketDataImportRun", runId.toString(), Map.of(
                "providerCode", run.getProviderCode(),
                "importType", run.getImportType(),
                "status", run.getStatus(),
                "recordsReceived", run.getRecordsReceived(),
                "recordsInserted", run.getRecordsInserted(),
                "recordsUpdated", run.getRecordsUpdated(),
                "recordsSkipped", run.getRecordsSkipped(),
                "recordsFailed", run.getRecordsFailed()));
    }

    @Transactional
    public void fail(UUID runId, String errorSummary) {
        MarketDataImportRun run = requireRun(runId);
        run.fail(errorSummary);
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
