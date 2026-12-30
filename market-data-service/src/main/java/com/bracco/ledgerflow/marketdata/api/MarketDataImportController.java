package com.bracco.ledgerflow.marketdata.api;

import com.bracco.ledgerflow.marketdata.provider.bcb.BcbSgsODataAdapter;
import com.bracco.ledgerflow.marketdata.domain.MarketDataImportRun;
import com.bracco.ledgerflow.marketdata.domain.MarketDataImportRunRepository;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.web.bind.annotation.GetMapping;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.Map;
import org.springframework.web.bind.annotation.PathVariable;
import com.bracco.ledgerflow.marketdata.provider.b3.B3CotahistMarketDataAdapter;
import java.io.IOException;
import org.springframework.http.MediaType;
import org.springframework.web.multipart.MultipartFile;
import com.bracco.ledgerflow.marketdata.provider.bls.BlsCpiMarketDataAdapter;
import com.bracco.ledgerflow.marketdata.provider.cvm.CvmMarketDataAdapter;
import com.bracco.ledgerflow.marketdata.provider.cvm.CvmFundCatalogImportService;
import com.bracco.ledgerflow.marketdata.provider.cvm.CvmFundDailyHistoryImportService;
import com.bracco.ledgerflow.marketdata.provider.cvm.CvmFundDocumentCatalogImportService;
import com.bracco.ledgerflow.marketdata.provider.cvm.CvmFundDocumentExtractionService;
import com.bracco.ledgerflow.marketdata.provider.tesouro.TreasuryDirectMarketDataAdapter;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import org.springframework.beans.factory.annotation.Value;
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
    private final TreasuryDirectMarketDataAdapter treasuryDirect;
    private final CvmMarketDataAdapter cvm;
    private final CvmFundCatalogImportService cvmFundCatalog;
    private final CvmFundDailyHistoryImportService cvmFundHistory;
    private final CvmFundDocumentCatalogImportService cvmFundDocuments;
    private final CvmFundDocumentExtractionService cvmFundDocumentExtraction;
    private final BcbSgsODataAdapter bcbSgs;
    private final BlsCpiMarketDataAdapter blsCpi;
    private final B3CotahistMarketDataAdapter b3Cotahist;
    private final String importToken;

    public MarketDataImportController(TreasuryDirectMarketDataAdapter treasuryDirect,
            CvmMarketDataAdapter cvm, CvmFundCatalogImportService cvmFundCatalog,
            CvmFundDailyHistoryImportService cvmFundHistory,
            CvmFundDocumentCatalogImportService cvmFundDocuments,
            CvmFundDocumentExtractionService cvmFundDocumentExtraction,
            BcbSgsODataAdapter bcbSgs, BlsCpiMarketDataAdapter blsCpi,
            B3CotahistMarketDataAdapter b3Cotahist,
            MarketDataImportRunRepository importRuns,
            @Value("${app.market-data.import-token:}") String importToken) {
        this.importRuns = importRuns;
        this.treasuryDirect = treasuryDirect;
        this.cvm = cvm;
        this.cvmFundCatalog = cvmFundCatalog;
        this.cvmFundHistory = cvmFundHistory;
        this.cvmFundDocuments = cvmFundDocuments;
        this.cvmFundDocumentExtraction = cvmFundDocumentExtraction;
        this.bcbSgs = bcbSgs;
        this.blsCpi = blsCpi;
        this.b3Cotahist = b3Cotahist;
        this.importToken = importToken == null ? "" : importToken.trim();
    }

    @GetMapping("/runs")
    public List<ImportRunResponse> getRecentRuns(
            @RequestHeader(name = "X-Market-Data-Import-Token", required = false) String providedToken,
            @RequestParam(defaultValue = "25") int limit) {
        authorize(providedToken);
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

    @PostMapping("/cvm/catalog")
    public ResponseEntity<?> importCvmFundCatalog(
            @RequestHeader(name = "X-Market-Data-Import-Token", required = false) String providedToken) {
        authorize(providedToken);
        return ResponseEntity.ok(cvmFundCatalog.importComplete("manual-api"));
    }

    @PostMapping("/cvm/history")
    public ResponseEntity<?> importCvmFundHistory(
            @RequestHeader(name = "X-Market-Data-Import-Token", required = false) String providedToken) {
        authorize(providedToken);
        return ResponseEntity.ok(cvmFundHistory.importFullHistory("manual-api"));
    }

    @PostMapping("/cvm/history/recent")
    public ResponseEntity<?> importRecentCvmFundHistory(
            @RequestHeader(name = "X-Market-Data-Import-Token", required = false) String providedToken) {
        authorize(providedToken);
        return ResponseEntity.ok(cvmFundHistory.importRecentHistory("manual-api"));
    }

    @PostMapping("/cvm/documents")
    public ResponseEntity<?> importCvmFundDocumentCatalog(
            @RequestHeader(name = "X-Market-Data-Import-Token", required = false) String providedToken) {
        authorize(providedToken);
        return ResponseEntity.ok(cvmFundDocuments.importResourceCatalog("manual-api"));
    }

    @PostMapping("/cvm/documents/extract")
    public ResponseEntity<?> extractCvmFundDocuments(
            @RequestHeader(name = "X-Market-Data-Import-Token", required = false) String providedToken) {
        authorize(providedToken);
        return ResponseEntity.ok(cvmFundDocumentExtraction.extractAllAvailableLaminae("manual-api"));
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

    @PostMapping("/b3-cotahist/{runId}/fail")
    public ResponseEntity<?> failB3Cotahist(
            @RequestHeader(name = "X-Market-Data-Import-Token", required = false) String providedToken,
            @PathVariable UUID runId,
            @org.springframework.web.bind.annotation.RequestBody ImportFailureRequest request) {
        authorize(providedToken);
        b3Cotahist.failImport(runId, request.errorSummary());
        return ResponseEntity.accepted().build();
    }

    public record ImportFailureRequest(String errorSummary) {}

    @PostMapping(value = "/b3-cotahist/{runId}", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<?> uploadB3Cotahist(
            @RequestHeader(name = "X-Market-Data-Import-Token", required = false) String providedToken,
            @PathVariable UUID runId,
            @RequestParam(value = "file", required = false) MultipartFile file) throws IOException {
        authorize(providedToken);
        if (file == null || file.isEmpty()) {
            b3Cotahist.failImport(runId, "O arquivo COTAHIST enviado está vazio ou ausente.");
            throw new IllegalArgumentException("An authorized COTAHIST TXT or ZIP file is required");
        }
        try (var input = file.getInputStream()) {
            return ResponseEntity.ok(b3Cotahist.importFile(input, file.getOriginalFilename(), runId));
        } catch (IOException exception) {
            b3Cotahist.failImport(runId, "Não foi possível ler o arquivo COTAHIST: " + exception.getMessage());
            throw exception;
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
