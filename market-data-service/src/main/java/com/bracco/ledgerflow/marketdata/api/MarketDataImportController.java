package com.bracco.ledgerflow.marketdata.api;

import com.bracco.ledgerflow.marketdata.provider.bcb.BcbSgsODataAdapter;
import com.bracco.ledgerflow.marketdata.domain.MarketDataImportRun;
import com.bracco.ledgerflow.marketdata.domain.MarketDataImportRunRepository;
import com.bracco.ledgerflow.marketdata.domain.MarketDataImportRunService;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.web.bind.annotation.GetMapping;
import java.time.Instant;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.Map;
import org.springframework.web.bind.annotation.PathVariable;
import com.bracco.ledgerflow.marketdata.provider.b3.B3CotahistMarketDataAdapter;
import com.bracco.ledgerflow.marketdata.provider.b3.CotahistUploadService;
import java.io.IOException;
import org.springframework.http.MediaType;
import org.springframework.web.multipart.MultipartFile;
import com.bracco.ledgerflow.marketdata.provider.bls.BlsCpiMarketDataAdapter;
import com.bracco.ledgerflow.marketdata.provider.cvm.CvmMarketDataAdapter;
import com.bracco.ledgerflow.marketdata.provider.tesouro.TreasuryDirectMarketDataAdapter;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/imports")
public class MarketDataImportController {

    private final MarketDataImportRunRepository importRuns;
    private final MarketDataImportRunService importRunService;
    private final TreasuryDirectMarketDataAdapter treasuryDirect;
    private final CvmMarketDataAdapter cvm;
    private final BcbSgsODataAdapter bcbSgs;
    private final BlsCpiMarketDataAdapter blsCpi;
    private final B3CotahistMarketDataAdapter b3Cotahist;
    private final String importToken;
    private final ObjectProvider<CotahistUploadService> cotahistUploads;
    private final long uploadSessionExpiryMinutes;

    public MarketDataImportController(TreasuryDirectMarketDataAdapter treasuryDirect,
            CvmMarketDataAdapter cvm, BcbSgsODataAdapter bcbSgs, BlsCpiMarketDataAdapter blsCpi,
            B3CotahistMarketDataAdapter b3Cotahist,
            MarketDataImportRunRepository importRuns,
            MarketDataImportRunService importRunService,
            ObjectProvider<CotahistUploadService> cotahistUploads,
            @Value("${app.market-data.import-token:}") String importToken,
            @Value("${app.market-data.cotahist.upload-url-ttl-minutes:30}") long uploadUrlTtlMinutes,
            @Value("${app.market-data.cotahist.upload-expiry-buffer-minutes:10}") long uploadExpiryBufferMinutes) {
        this.importRuns = importRuns;
        this.importRunService = importRunService;
        this.treasuryDirect = treasuryDirect;
        this.cvm = cvm;
        this.bcbSgs = bcbSgs;
        this.blsCpi = blsCpi;
        this.b3Cotahist = b3Cotahist;
        this.importToken = importToken == null ? "" : importToken.trim();
        this.cotahistUploads = cotahistUploads;
        this.uploadSessionExpiryMinutes = uploadUrlTtlMinutes + uploadExpiryBufferMinutes;
    }

    @GetMapping("/runs")
    public List<ImportRunResponse> getRecentRuns(
            @RequestHeader(name = "X-Market-Data-Import-Token", required = false) String providedToken,
            @RequestParam(defaultValue = "25") int limit) {
        authorize(providedToken);
        importRunService.expireStaleUploads(Duration.ofMinutes(uploadSessionExpiryMinutes));
        int pageSize = Math.max(1, Math.min(limit, 100));
        return importRuns.findAllByOrderByStartedAtDesc(
                PageRequest.of(0, pageSize, Sort.by(Sort.Direction.DESC, "startedAt")))
                .stream()
                .map(ImportRunResponse::from)
                .toList();
    }

    @PostMapping("/tesouro-direto")
    public ResponseEntity<?> importTreasuryDirect(
            @RequestHeader(name = "X-Market-Data-Import-Token", required = false) String providedToken) {
        authorize(providedToken);
        return ResponseEntity.ok(treasuryDirect.importLatest("manual-api"));
    }

    @PostMapping("/cvm")
    public ResponseEntity<?> importCvm(
            @RequestHeader(name = "X-Market-Data-Import-Token", required = false) String providedToken) {
        authorize(providedToken);
        return ResponseEntity.ok(cvm.importLatest("manual-api"));
    }

    @PostMapping("/bcb-sgs")
    public ResponseEntity<?> importBcbRecent(
            @RequestHeader(name = "X-Market-Data-Import-Token", required = false) String providedToken,
            @RequestParam(defaultValue = "90") int lookbackDays) {
        authorize(providedToken);
        return ResponseEntity.ok(bcbSgs.importRecent(lookbackDays, "manual-api"));
    }

    @PostMapping("/bcb-sgs/history")
    public ResponseEntity<?> importBcbHistory(
            @RequestHeader(name = "X-Market-Data-Import-Token", required = false) String providedToken) {
        authorize(providedToken);
        return ResponseEntity.ok(bcbSgs.importHistory("manual-api"));
    }

    @PostMapping("/bls-cpi")
    public ResponseEntity<?> importBlsCpi(
            @RequestHeader(name = "X-Market-Data-Import-Token", required = false) String providedToken) {
        authorize(providedToken);
        return ResponseEntity.ok(blsCpi.importLatestTenYears("manual-api"));
    }

    @PostMapping("/b3-cotahist/upload-session")
    public ResponseEntity<?> createCotahistUploadSession(
            @RequestHeader(name = "X-Market-Data-Import-Token", required = false) String providedToken,
            @RequestParam("fileName") String fileName,
            @RequestParam("sizeBytes") long sizeBytes) {
        authorize(providedToken);
        importRunService.expireStaleUploads(Duration.ofMinutes(uploadSessionExpiryMinutes));
        CotahistUploadService service = cotahistUploads.getIfAvailable();
        if (service == null) {
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                    .body(Map.of("message", "Asynchronous COTAHIST upload is not enabled on this Market Data service."));
        }
        return ResponseEntity.accepted().body(service.start(fileName, sizeBytes, "manual-api"));
    }

    @PostMapping("/b3-cotahist/{runId}/complete")
    public ResponseEntity<?> completeCotahistUpload(
            @RequestHeader(name = "X-Market-Data-Import-Token", required = false) String providedToken,
            @PathVariable UUID runId) {
        authorize(providedToken);
        CotahistUploadService service = cotahistUploads.getIfAvailable();
        if (service == null) {
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                    .body(Map.of("message", "Asynchronous COTAHIST upload is not enabled on this Market Data service."));
        }
        return ResponseEntity.accepted().body(service.complete(runId));
    }

    @PostMapping("/b3-cotahist/start")
    public ResponseEntity<?> startB3Cotahist(
            @RequestHeader(name = "X-Market-Data-Import-Token", required = false) String providedToken,
            @RequestParam("fileName") String fileName) {
        authorize(providedToken);
        if (fileName == null || fileName.isBlank()) {
            throw new IllegalArgumentException("A COTAHIST file name is required");
        }
        String normalized = java.nio.file.Path.of(fileName).getFileName().toString().toLowerCase(java.util.Locale.ROOT);
        if (!normalized.endsWith(".txt") && !normalized.endsWith(".zip")) {
            throw new IllegalArgumentException("Only COTAHIST TXT or ZIP files are supported");
        }
        UUID runId = b3Cotahist.startImport(fileName, "manual-api");
        return ResponseEntity.accepted().body(Map.of("runId", runId));
    }

    @PostMapping(value = "/b3-cotahist/{runId}", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<?> uploadB3Cotahist(
            @RequestHeader(name = "X-Market-Data-Import-Token", required = false) String providedToken,
            @PathVariable UUID runId,
            @RequestParam("file") MultipartFile file) throws IOException {
        authorize(providedToken);
        if (file.isEmpty()) {
            throw new IllegalArgumentException("An authorized COTAHIST TXT or ZIP file is required");
        }
        try (var input = file.getInputStream()) {
            return ResponseEntity.ok(b3Cotahist.importFile(input, file.getOriginalFilename(), runId));
        }
    }

    @PostMapping(value = "/b3-cotahist", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<?> importB3Cotahist(
            @RequestHeader(name = "X-Market-Data-Import-Token", required = false) String providedToken,
            @RequestParam("file") MultipartFile file) throws IOException {
        authorize(providedToken);
        if (file.isEmpty()) {
            throw new IllegalArgumentException("An authorized COTAHIST TXT or ZIP file is required");
        }
        try (var input = file.getInputStream()) {
            return ResponseEntity.ok(b3Cotahist.importFile(input, file.getOriginalFilename(), "manual-api"));
        }
    }

    public record ImportRunResponse(
            UUID id, String providerCode, String importType, String status,
            Instant startedAt, Instant finishedAt, long recordsReceived,
            long recordsInserted, long recordsUpdated, long recordsSkipped,
            long recordsFailed, String errorSummary) {
        static ImportRunResponse from(MarketDataImportRun run) {
            return new ImportRunResponse(run.getId(), run.getProviderCode(), run.getImportType(),
                    run.getStatus(), run.getStartedAt(), run.getFinishedAt(),
                    run.getRecordsReceived(), run.getRecordsInserted(), run.getRecordsUpdated(),
                    run.getRecordsSkipped(), run.getRecordsFailed(), run.getErrorSummary());
        }
    }

    private void authorize(String providedToken) {
        if (importToken.isBlank()) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "Manual imports require MARKET_DATA_IMPORT_TOKEN to be configured");
        }
        if (providedToken == null || !MessageDigest.isEqual(
                importToken.getBytes(StandardCharsets.UTF_8),
                providedToken.getBytes(StandardCharsets.UTF_8))) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid import token");
        }
    }
}
