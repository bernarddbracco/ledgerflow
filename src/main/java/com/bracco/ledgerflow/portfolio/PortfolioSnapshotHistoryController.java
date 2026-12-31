package com.bracco.ledgerflow.portfolio;

import com.bracco.ledgerflow.portfolio.history.HistoricalSnapshotPreflightService;
import com.bracco.ledgerflow.portfolio.history.HistoricalSnapshotProcessingService;
import com.bracco.ledgerflow.user.CurrentUserService;
import com.bracco.ledgerflow.user.User;
import com.bracco.ledgerflow.instrument.InvestmentInstrument;
import com.bracco.ledgerflow.instrument.InvestmentInstrumentRepository;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Owner-scoped API for manual historical position snapshot processing and review. */
@RestController
@RequestMapping("/api/portfolios/{portfolioId}/snapshot-history")
public class PortfolioSnapshotHistoryController {
    private final CurrentUserService currentUserService;
    private final PortfolioRepository portfolioRepository;
    private final PortfolioPositionSnapshotRepository snapshots;
    private final InvestmentInstrumentRepository instruments;
    private final PortfolioPositionSnapshotVersionRepository versions;
    private final PortfolioSnapshotRecalculationRunRepository runs;
    private final PortfolioSnapshotRecalculationRunService runService;
    private final HistoricalSnapshotPreflightService preflight;
    private final HistoricalSnapshotProcessingService processing;
    private final PortfolioSnapshotPriceInvalidationService invalidations;

    public PortfolioSnapshotHistoryController(
            CurrentUserService currentUserService,
            PortfolioRepository portfolioRepository,
            PortfolioPositionSnapshotRepository snapshots,
            InvestmentInstrumentRepository instruments,
            PortfolioPositionSnapshotVersionRepository versions,
            PortfolioSnapshotRecalculationRunRepository runs,
            PortfolioSnapshotRecalculationRunService runService,
            HistoricalSnapshotPreflightService preflight,
            HistoricalSnapshotProcessingService processing,
            PortfolioSnapshotPriceInvalidationService invalidations) {
        this.currentUserService = currentUserService;
        this.portfolioRepository = portfolioRepository;
        this.snapshots = snapshots;
        this.instruments = instruments;
        this.versions = versions;
        this.runs = runs;
        this.runService = runService;
        this.preflight = preflight;
        this.processing = processing;
        this.invalidations = invalidations;
    }

    @PostMapping("/preflight")
    public PreflightResponse preflight(
            @PathVariable UUID portfolioId,
            @Valid @RequestBody EndDateRequest request,
            @AuthenticationPrincipal Object principal) {
        User owner = currentUserService.getAuthenticatedUser(principal);
        HistoricalSnapshotPreflightService.PreflightResult result =
                preflight.inspect(owner.getId(), portfolioId, request.endDate());
        var instrumentIds = result.instruments().stream()
                .map(HistoricalSnapshotPreflightService.InstrumentCoverage::instrumentId).toList();
        java.util.Map<UUID, InvestmentInstrument> instrumentById = new java.util.HashMap<>();
        instruments.findAllById(instrumentIds).forEach(instrument ->
                instrumentById.put(instrument.getId(), instrument));
        List<InstrumentCoverageResponse> coverage = result.instruments().stream().map(item -> {
            InvestmentInstrument instrument = instrumentById.get(item.instrumentId());
            return new InstrumentCoverageResponse(item.instrumentId(),
                    instrument == null ? null : instrument.getCode(),
                    instrument == null ? null : instrument.getName(),
                    item.firstPositionDate(), item.priceObservationCount(),
                    item.carriedForwardCandidateDays(), item.noPriorPriceCandidateDays(),
                    item.unverifiedWeekdays());
        }).toList();
        return new PreflightResponse(result.portfolioId(), result.endDate(), result.sourceEventCount(),
                result.priceObservationCount(), result.instrumentCount(), result.unverifiedWeekdayCount(),
                result.carriedForwardCandidateDays(), result.noPriorPriceCandidateDays(),
                result.exchangeHolidayCalendarVerified(), coverage);
    }

    @PostMapping("/runs")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public RunResponse start(
            @PathVariable UUID portfolioId,
            @Valid @RequestBody ManualRunRequest request,
            @AuthenticationPrincipal Object principal) {
        User owner = currentUserService.getAuthenticatedUser(principal);
        HistoricalSnapshotPreflightService.PreflightResult preview =
                preflight.inspect(owner.getId(), portfolioId, request.endDate());
        if (!preview.exchangeHolidayCalendarVerified() && !request.acceptUnverifiedCalendar()) {
            throw new IllegalArgumentException(
                    "The exchange holiday calendar is not configured. Review the unverified weekdays and explicitly confirm before processing.");
        }
        PortfolioSnapshotRecalculationRun run =
                processing.requestManualRun(owner.getId(), portfolioId, request.endDate());
        processing.execute(owner.getId(), portfolioId, run.getId(),
                run.getReferenceDateFrom(), run.getReferenceDateTo());
        return RunResponse.from(run);
    }


    @GetMapping("/invalidations")
    public List<InvalidationResponse> listInvalidations(
            @PathVariable UUID portfolioId,
            @AuthenticationPrincipal Object principal) {
        User owner = currentUserService.getAuthenticatedUser(principal);
        requireOwnedPortfolio(owner.getId(), portfolioId);
        return invalidations.pending(owner.getId(), portfolioId).stream().map(value -> {
            InvestmentInstrument instrument = instruments.findById(value.getInstrumentId()).orElse(null);
            return new InvalidationResponse(value.getInstrumentId(),
                    instrument == null ? null : instrument.getCode(),
                    instrument == null ? null : instrument.getName(),
                    value.getEarliestReferenceDate(), value.getLatestPriceReferenceDate(),
                    value.getPriceSource(), value.getReason());
        }).toList();
    }

    @PostMapping("/invalidations/{instrumentId}/reprocess")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public RunResponse reprocessChangedPrice(
            @PathVariable UUID portfolioId,
            @PathVariable UUID instrumentId,
            @Valid @RequestBody ManualRunRequest request,
            @AuthenticationPrincipal Object principal) {
        User owner = currentUserService.getAuthenticatedUser(principal);
        requireOwnedPortfolio(owner.getId(), portfolioId);
        HistoricalSnapshotPreflightService.PreflightResult preview =
                preflight.inspect(owner.getId(), portfolioId, request.endDate());
        if (!preview.exchangeHolidayCalendarVerified() && !request.acceptUnverifiedCalendar()) {
            throw new IllegalArgumentException(
                    "The exchange holiday calendar is not configured. Review the unverified weekdays and explicitly confirm before processing.");
        }
        var invalidation = invalidations.pending(owner.getId(), portfolioId).stream()
                .filter(value -> value.getInstrumentId().equals(instrumentId)).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("No pending price recalculation exists for this instrument"));
        if (request.endDate().isBefore(invalidation.getEarliestReferenceDate())) {
            throw new IllegalArgumentException("End date cannot precede the required recalculation date");
        }
        PortfolioSnapshotRecalculationRun run = processing.requestPriceCorrectionRun(
                owner.getId(), portfolioId, instrumentId, invalidation.getEarliestReferenceDate(),
                request.endDate(), invalidation.getSourcePriceId(), invalidation.getReason());
        processing.executeInstrument(owner.getId(), portfolioId, instrumentId, run.getId(),
                invalidation.getSourcePriceId(), run.getReferenceDateFrom(), run.getReferenceDateTo());
        return RunResponse.from(run);
    }

    @GetMapping("/runs")
    public List<RunResponse> listRuns(
            @PathVariable UUID portfolioId,
            @AuthenticationPrincipal Object principal) {
        User owner = currentUserService.getAuthenticatedUser(principal);
        requireOwnedPortfolio(owner.getId(), portfolioId);
        return runs.findAllByOwnerIdAndPortfolioIdOrderByCreatedAtDesc(owner.getId(), portfolioId)
                .stream().map(RunResponse::from).toList();
    }

    @GetMapping("/runs/{runId}")
    public RunResponse getRun(
            @PathVariable UUID portfolioId,
            @PathVariable UUID runId,
            @AuthenticationPrincipal Object principal) {
        User owner = currentUserService.getAuthenticatedUser(principal);
        requireOwnedPortfolio(owner.getId(), portfolioId);
        PortfolioSnapshotRecalculationRun run = runService.get(owner.getId(), runId);
        if (!portfolioId.equals(run.getPortfolioId())) {
            throw new IllegalArgumentException("Snapshot run does not belong to this portfolio");
        }
        return RunResponse.from(run);
    }

    @GetMapping("/snapshots")
    public List<SnapshotResponse> listSnapshots(
            @PathVariable UUID portfolioId,
            @RequestParam LocalDate fromDate,
            @RequestParam LocalDate toDate,
            @AuthenticationPrincipal Object principal) {
        User owner = currentUserService.getAuthenticatedUser(principal);
        requireOwnedPortfolio(owner.getId(), portfolioId);
        if (fromDate.isAfter(toDate)) throw new IllegalArgumentException("From date cannot be after end date");
        List<PortfolioPositionSnapshot> result =
                snapshots.findAllByPortfolioIdAndReferenceDateBetweenOrderByReferenceDateAscInstrumentIdAsc(
                        portfolioId, fromDate, toDate);
        var instrumentIds = result.stream().map(PortfolioPositionSnapshot::getInstrumentId).distinct().toList();
        java.util.Map<UUID, InvestmentInstrument> instrumentById = new java.util.HashMap<>();
        instruments.findAllById(instrumentIds).forEach(instrument -> instrumentById.put(instrument.getId(), instrument));
        return result.stream().map(snapshot -> SnapshotResponse.from(snapshot, instrumentById.get(snapshot.getInstrumentId())))
                .toList();
    }

    @GetMapping("/snapshots/{instrumentId}/{referenceDate}/versions")
    public List<VersionResponse> listVersions(
            @PathVariable UUID portfolioId,
            @PathVariable UUID instrumentId,
            @PathVariable LocalDate referenceDate,
            @AuthenticationPrincipal Object principal) {
        User owner = currentUserService.getAuthenticatedUser(principal);
        requireOwnedPortfolio(owner.getId(), portfolioId);
        return versions.findAllByPortfolioIdAndInstrumentIdAndReferenceDateOrderByVersionNumberAsc(
                        portfolioId, instrumentId, referenceDate)
                .stream().map(VersionResponse::from).toList();
    }

    private void requireOwnedPortfolio(UUID ownerId, UUID portfolioId) {
        portfolioRepository.findByIdAndOwnerId(portfolioId, ownerId)
                .orElseThrow(() -> new PortfolioNotFoundException(portfolioId));
    }

    public record PreflightResponse(UUID portfolioId, LocalDate endDate, int sourceEventCount,
            int priceObservationCount, int instrumentCount, int unverifiedWeekdayCount,
            int carriedForwardCandidateDays, int noPriorPriceCandidateDays,
            boolean exchangeHolidayCalendarVerified, List<InstrumentCoverageResponse> instruments) {
    }

    public record InstrumentCoverageResponse(UUID instrumentId, String instrumentCode, String instrumentName,
            LocalDate firstPositionDate, int priceObservationCount, int carriedForwardCandidateDays,
            int noPriorPriceCandidateDays, List<LocalDate> unverifiedWeekdays) {
    }

    public record InvalidationResponse(UUID instrumentId, String instrumentCode, String instrumentName,
            LocalDate earliestReferenceDate, LocalDate latestPriceReferenceDate,
            String priceSource, String reason) {
    }

    public record EndDateRequest(@NotNull LocalDate endDate) {
    }

    public record ManualRunRequest(@NotNull LocalDate endDate, boolean acceptUnverifiedCalendar) {
    }

    public record RunResponse(
            UUID id, UUID portfolioId, LocalDate fromDate, LocalDate toDate, String reason,
            String triggerType, String status, int affectedPositionsCount, int createdVersionsCount,
            String errorDetails, java.time.Instant startedAt, java.time.Instant completedAt) {
        static RunResponse from(PortfolioSnapshotRecalculationRun run) {
            return new RunResponse(run.getId(), run.getPortfolioId(), run.getReferenceDateFrom(),
                    run.getReferenceDateTo(), run.getReason(), run.getTriggerType().name(),
                    run.getStatus().name(), run.getAffectedPositionsCount(), run.getCreatedVersionsCount(),
                    run.getErrorDetails(), run.getStartedAt(), run.getCompletedAt());
        }
    }

    public record SnapshotResponse(
            UUID id, UUID portfolioId, UUID instrumentId, String instrumentCode, String instrumentName,
            String assetClass, LocalDate referenceDate,
            java.math.BigDecimal quantity, java.math.BigDecimal averageCost,
            java.math.BigDecimal costBasis, java.math.BigDecimal closingPrice,
            java.math.BigDecimal marketValue, java.math.BigDecimal realizedPnl,
            java.math.BigDecimal unrealizedPnl, java.math.BigDecimal purchaseAmount,
            java.math.BigDecimal saleAmount, java.math.BigDecimal cashDistributionsReceivedAmount,
            String currency, String qualityStatus, UUID currentVersionId, java.time.Instant calculatedAt) {
        static SnapshotResponse from(PortfolioPositionSnapshot snapshot, InvestmentInstrument instrument) {
            return new SnapshotResponse(snapshot.getId(), snapshot.getPortfolioId(), snapshot.getInstrumentId(),
                    instrument == null ? null : instrument.getCode(),
                    instrument == null ? null : instrument.getName(),
                    instrument == null ? null : instrument.getAssetClass().name(),
                    snapshot.getReferenceDate(), snapshot.getQuantity(), snapshot.getAverageCost(),
                    snapshot.getCostBasis(), snapshot.getClosingPrice(), snapshot.getMarketValue(),
                    snapshot.getRealizedPnl(), snapshot.getUnrealizedPnl(), snapshot.getPurchaseAmount(),
                    snapshot.getSaleAmount(), snapshot.getCashDistributionsReceivedAmount(),
                    snapshot.getCurrency(), snapshot.getQualityStatus().name(),
                    snapshot.getCurrentVersionId(), snapshot.getCalculatedAt());
        }
    }

    public record VersionResponse(
            UUID id, int versionNumber, String snapshotType, java.math.BigDecimal quantity,
            java.math.BigDecimal averageCost, java.math.BigDecimal costBasis,
            java.math.BigDecimal closingPrice, java.math.BigDecimal marketValue,
            java.math.BigDecimal realizedPnl, java.math.BigDecimal unrealizedPnl,
            String currency, String qualityStatus, String sourceFingerprint,
            UUID priceReferenceId, String priceSource, java.math.BigDecimal priceValue,
            String priceCurrency, java.time.Instant priceEffectiveAt, java.time.Instant priceRecordedAt,
            UUID recalculationRunId, UUID supersedesVersionId,
            java.time.Instant calculatedAt, java.time.Instant recordedAt) {
        static VersionResponse from(PortfolioPositionSnapshotVersion version) {
            return new VersionResponse(version.getId(), version.getVersionNumber(),
                    version.getSnapshotType().name(), version.getQuantity(), version.getAverageCost(),
                    version.getCostBasis(), version.getClosingPrice(), version.getMarketValue(),
                    version.getRealizedPnl(), version.getUnrealizedPnl(), version.getCurrency(),
                    version.getQualityStatus().name(), version.getSourceFingerprint(),
                    version.getPriceReferenceId(), version.getPriceSource(), version.getPriceValue(),
                    version.getPriceCurrency(), version.getPriceEffectiveAt(), version.getPriceRecordedAt(),
                    version.getRecalculationRunId(), version.getSupersedesVersionId(),
                    version.getCalculatedAt(), version.getRecordedAt());
        }
    }
}
