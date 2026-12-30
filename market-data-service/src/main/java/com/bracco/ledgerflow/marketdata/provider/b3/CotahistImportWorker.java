package com.bracco.ledgerflow.marketdata.provider.b3;

import com.bracco.ledgerflow.marketdata.domain.MarketDataImportRun;
import com.bracco.ledgerflow.marketdata.domain.MarketDataImportRunService;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.stereotype.Service;

import java.io.InputStream;
import java.util.UUID;

@Service
@ConditionalOnExpression("'${app.market-data.cotahist.async-enabled:false}' == 'true' and '${app.market-data.cotahist.worker-enabled:false}' == 'true'")
public class CotahistImportWorker {

    private final CotahistGcsStorage storage;
    private final B3CotahistMarketDataAdapter adapter;
    private final MarketDataImportRunService importRuns;

    public CotahistImportWorker(CotahistGcsStorage storage, B3CotahistMarketDataAdapter adapter,
            MarketDataImportRunService importRuns) {
        this.storage = storage;
        this.adapter = adapter;
        this.importRuns = importRuns;
    }

    public void process(CotahistImportEvent event) {
        if (event.schemaVersion() != 1) {
            throw new IllegalArgumentException("Unsupported COTAHIST Pub/Sub event schema version");
        }
        UUID runId = UUID.fromString(event.importRunId());
        MarketDataImportRun run = importRuns.get(runId);
        if (run.isTerminal()) return;
        validateObjectReference(run, event);

        if (!importRuns.claimForProcessing(runId)) {
            MarketDataImportRun current = importRuns.get(runId);
            if (current.isTerminal()) return;
            throw new IllegalStateException("COTAHIST import is already being processed; retry delivery later");
        }

        try (InputStream input = storage.open(event.bucket(), event.objectName(), event.generation())) {
            adapter.importFileForWorker(input, event.fileName(), runId);
        } catch (Exception exception) {
            importRuns.releaseForRetry(runId);
            throw new IllegalStateException("COTAHIST worker processing failed; Pub/Sub will retry", exception);
        }
    }

    public void failFromDeadLetter(CotahistImportEvent event) {
        UUID runId = UUID.fromString(event.importRunId());
        importRuns.failFromDeadLetter(runId, "COTAHIST processing exhausted Pub/Sub delivery attempts");
    }

    private void validateObjectReference(MarketDataImportRun run, CotahistImportEvent event) {
        if (!event.bucket().equals(run.getStorageBucket())
                || !event.objectName().equals(run.getStorageObjectName())
                || run.getStorageGeneration() == null
                || run.getStorageGeneration() != event.generation()
                || !event.crc32c().equals(run.getStorageCrc32c())
                || event.sizeBytes() != run.getFileSizeBytes()
                || !event.fileName().equals(run.getFileName())) {
            throw new IllegalArgumentException("COTAHIST event does not match the persisted import object");
        }
    }
}
