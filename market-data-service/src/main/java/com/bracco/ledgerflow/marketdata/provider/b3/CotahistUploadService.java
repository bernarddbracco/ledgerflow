package com.bracco.ledgerflow.marketdata.provider.b3;

import com.bracco.ledgerflow.marketdata.domain.MarketDataImportRun;
import com.bracco.ledgerflow.marketdata.domain.MarketDataImportRunService;
import com.google.cloud.storage.Blob;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.stereotype.Service;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;

import java.net.URL;
import java.nio.file.Path;
import java.time.Instant;
import java.time.Duration;
import java.util.Map;
import java.util.UUID;

@Service
@ConditionalOnExpression("'${app.market-data.cotahist.async-enabled:false}' == 'true' and '${app.market-data.cotahist.worker-enabled:false}' != 'true'")
public class CotahistUploadService {

    private static final Logger log = LoggerFactory.getLogger(CotahistUploadService.class);

    private final CotahistGcsStorage storage;
    private final CotahistPubSubPublisher publisher;
    private final MarketDataImportRunService importRuns;
    private final String bucket;
    private final long maxFileBytes;
    private final long uploadUrlTtlMinutes;
    private final MeterRegistry meterRegistry;

    public CotahistUploadService(
            CotahistGcsStorage storage,
            CotahistPubSubPublisher publisher,
            MarketDataImportRunService importRuns,
            MeterRegistry meterRegistry,
            @Value("${app.market-data.cotahist.bucket}") String bucket,
            @Value("${app.market-data.cotahist.max-file-bytes:209715200}") long maxFileBytes,
            @Value("${app.market-data.cotahist.upload-url-ttl-minutes:30}") long uploadUrlTtlMinutes) {
        this.storage = storage;
        this.publisher = publisher;
        this.importRuns = importRuns;
        this.bucket = bucket;
        this.maxFileBytes = maxFileBytes;
        this.uploadUrlTtlMinutes = uploadUrlTtlMinutes;
        this.meterRegistry = meterRegistry;
        if (bucket == null || bucket.isBlank()) {
            throw new IllegalStateException("MARKET_DATA_COTAHIST_BUCKET must be configured when asynchronous COTAHIST imports are enabled");
        }
    }

    public UploadSession start(String requestedFileName, long sizeBytes, String requestedBy) {
        String fileName = safeFileName(requestedFileName);
        if (sizeBytes < 1 || sizeBytes > maxFileBytes) {
            throw new IllegalArgumentException("COTAHIST file must be between 1 byte and " + maxFileBytes + " bytes");
        }
        String lowerName = fileName.toLowerCase(java.util.Locale.ROOT);
        String contentType;
        if (lowerName.endsWith(".zip")) contentType = "application/zip";
        else if (lowerName.endsWith(".txt")) contentType = "text/plain";
        else throw new IllegalArgumentException("Only COTAHIST TXT or ZIP files are supported");

        UUID runId = UUID.randomUUID();
        String objectName = "cotahist/" + runId + "/" + fileName;
        URL uploadUrl = storage.createSignedUploadUrl(bucket, objectName, contentType, uploadUrlTtlMinutes, maxFileBytes);
        importRuns.startUpload(runId, bucket, objectName, fileName, contentType, sizeBytes, requestedBy);
        log.info("Created COTAHIST upload session: runId={}, fileName={}, sizeBytes={}", runId, fileName, sizeBytes);
        return new UploadSession(runId, uploadUrl.toString(), Map.of(
                "Content-Type", contentType,
                "x-goog-content-length-range", "1," + maxFileBytes,
                "x-goog-if-generation-match", "0"),
                Instant.now().plusSeconds(uploadUrlTtlMinutes * 60));
    }

    public CompletionResult complete(UUID runId) {
        MarketDataImportRun run = importRuns.get(runId);
        if (run.isTerminal() || "RUNNING".equals(run.getStatus())) {
            return new CompletionResult(runId, run.getStatus());
        }
        if (!"UPLOADING".equals(run.getStatus()) && !"QUEUED".equals(run.getStatus())) {
            throw new IllegalStateException("COTAHIST import run cannot be completed from status " + run.getStatus());
        }
        Blob blob = storage.find(run.getStorageBucket(), run.getStorageObjectName());
        if (blob == null || blob.getGeneration() == null || blob.getCrc32c() == null) {
            throw new IllegalStateException("Uploaded COTAHIST object is not available or lacks integrity metadata");
        }
        long actualSize = blob.getSize() == null ? -1 : blob.getSize();
        if (actualSize < 1 || actualSize > maxFileBytes) {
            throw new IllegalArgumentException("Uploaded COTAHIST object exceeds the configured size limit");
        }
        String actualContentType = blob.getContentType();
        importRuns.queueUploaded(runId, blob.getGeneration(), blob.getCrc32c(), actualSize, actualContentType);
        if ("UPLOADING".equals(run.getStatus()) && run.getStartedAt() != null) {
            Timer.builder("ledgerflow.cotahist.upload.duration")
                    .description("Time between COTAHIST upload-session creation and upload completion")
                    .publishPercentileHistogram()
                    .register(meterRegistry)
                    .record(Duration.between(run.getStartedAt(), Instant.now()));
            meterRegistry.summary("ledgerflow.cotahist.upload.bytes")
                    .record(actualSize);
        }

        CotahistImportEvent event = new CotahistImportEvent(1, runId.toString(),
                run.getStorageBucket(), run.getStorageObjectName(), blob.getGeneration(),
                blob.getCrc32c(), run.getFileName(), actualContentType, actualSize);
        // A repeated completion request may publish a duplicate. The worker claims runs atomically and is idempotent.
        publisher.publish(event);
        log.info("Queued COTAHIST import in Pub/Sub: runId={}, generation={}, sizeBytes={}",
                runId, blob.getGeneration(), actualSize);
        return new CompletionResult(runId, "QUEUED");
    }

    private String safeFileName(String originalFileName) {
        if (originalFileName == null || originalFileName.isBlank()) {
            throw new IllegalArgumentException("A COTAHIST file name is required");
        }
        String fileName = Path.of(originalFileName).getFileName().toString();
        if (fileName.length() > 255 || fileName.contains("..")) {
            throw new IllegalArgumentException("Invalid COTAHIST file name");
        }
        return fileName;
    }

    public record UploadSession(UUID runId, String uploadUrl, Map<String, String> uploadHeaders, Instant expiresAt) {}
    public record CompletionResult(UUID runId, String status) {}
}
