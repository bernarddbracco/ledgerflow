package com.bracco.ledgerflow.portfolio.history;

import com.bracco.ledgerflow.portfolio.PortfolioPositionSnapshotType;
import com.bracco.ledgerflow.portfolio.PortfolioPositionSnapshotVersion;
import com.bracco.ledgerflow.portfolio.PortfolioPositionSnapshotVersionRepository;
import com.bracco.ledgerflow.portfolio.PortfolioPositionSnapshotService;
import com.bracco.ledgerflow.portfolio.PortfolioSnapshotRecalculationRunService;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Stages bounded output batches in independent transactions, then promotes the
 * complete run in one transaction. A failed reconstruction never exposes a
 * partially published portfolio history.
 */
@Service
public class HistoricalSnapshotBatchPublisher {
    public static final int DEFAULT_BATCH_SIZE = 100;

    private final PortfolioPositionSnapshotService snapshotService;
    private final PortfolioPositionSnapshotVersionRepository versionRepository;
    private final JdbcTemplate jdbcTemplate;
    private final ObjectMapper objectMapper;
    private final PortfolioSnapshotRecalculationRunService runs;

    public HistoricalSnapshotBatchPublisher(
            PortfolioPositionSnapshotService snapshotService,
            PortfolioPositionSnapshotVersionRepository versionRepository,
            JdbcTemplate jdbcTemplate,
            ObjectMapper objectMapper,
            PortfolioSnapshotRecalculationRunService runs) {
        this.snapshotService = snapshotService;
        this.versionRepository = versionRepository;
        this.jdbcTemplate = jdbcTemplate;
        this.objectMapper = objectMapper;
        this.runs = runs;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void stage(UUID ownerId, UUID portfolioId, UUID runId, List<DailyPositionSnapshot> snapshots) {
        if (ownerId == null || portfolioId == null || runId == null || snapshots == null) {
            throw new IllegalArgumentException("Snapshot staging request is invalid");
        }
        if (snapshots.isEmpty()) return;
        List<Object[]> batch = new ArrayList<>(snapshots.size());
        for (DailyPositionSnapshot snapshot : snapshots) {
            try {
                batch.add(new Object[]{ownerId, portfolioId, runId, snapshot.instrumentId(),
                        snapshot.referenceDate(), objectMapper.writeValueAsString(snapshot)});
            } catch (JsonProcessingException exception) {
                throw new IllegalStateException("Historical snapshot could not be staged", exception);
            }
        }
        jdbcTemplate.batchUpdate("""
                INSERT INTO public.portfolio_position_snapshot_staging (
                    owner_id, portfolio_id, run_id, instrument_id, reference_date, snapshot_data
                ) VALUES (?, ?, ?, ?, ?, ?::jsonb)
                ON CONFLICT (run_id, instrument_id, reference_date)
                DO UPDATE SET snapshot_data = EXCLUDED.snapshot_data
                """, batch);
    }

    /**
     * Promotes all staged rows under one database transaction. Pagination keeps
     * application memory bounded while transaction rollback preserves all-or-nothing
     * visibility for the run.
     */
    @Transactional
    public PublicationResult promote(UUID ownerId, UUID portfolioId, UUID runId, int calculationVersion) {
        if (ownerId == null || portfolioId == null || runId == null || calculationVersion <= 0) {
            throw new IllegalArgumentException("Snapshot promotion request is invalid");
        }
        int processed = 0;
        int created = 0;
        int unchanged = 0;
        Instant calculatedAt = Instant.now();
        UUID lastInstrumentId = null;
        java.time.LocalDate lastReferenceDate = null;
        while (true) {
            List<StagedRow> page;
            if (lastInstrumentId == null) {
                page = jdbcTemplate.query("""
                        SELECT instrument_id, reference_date, snapshot_data::text
                        FROM public.portfolio_position_snapshot_staging
                        WHERE owner_id = ? AND portfolio_id = ? AND run_id = ?
                        ORDER BY instrument_id, reference_date
                        LIMIT ?
                        """, (rs, rowNum) -> new StagedRow(
                                rs.getObject("instrument_id", UUID.class),
                                rs.getDate("reference_date").toLocalDate(),
                                rs.getString("snapshot_data")),
                        ownerId, portfolioId, runId, DEFAULT_BATCH_SIZE);
            } else {
                page = jdbcTemplate.query("""
                        SELECT instrument_id, reference_date, snapshot_data::text
                        FROM public.portfolio_position_snapshot_staging
                        WHERE owner_id = ? AND portfolio_id = ? AND run_id = ?
                          AND (instrument_id, reference_date) > (?, ?)
                        ORDER BY instrument_id, reference_date
                        LIMIT ?
                        """, (rs, rowNum) -> new StagedRow(
                                rs.getObject("instrument_id", UUID.class),
                                rs.getDate("reference_date").toLocalDate(),
                                rs.getString("snapshot_data")),
                        ownerId, portfolioId, runId, lastInstrumentId, lastReferenceDate, DEFAULT_BATCH_SIZE);
            }
            if (page.isEmpty()) break;
            for (StagedRow row : page) {
                DailyPositionSnapshot snapshot;
                try {
                    snapshot = objectMapper.readValue(row.snapshotData(), DailyPositionSnapshot.class);
                } catch (JsonProcessingException exception) {
                    throw new IllegalStateException("Staged historical snapshot could not be read", exception);
                }
                boolean createdVersion = publishOne(ownerId, portfolioId, runId,
                        calculationVersion, calculatedAt, snapshot);
                if (createdVersion) created++; else unchanged++;
                processed++;
            }
            StagedRow last = page.get(page.size() - 1);
            lastInstrumentId = last.instrumentId();
            lastReferenceDate = last.referenceDate();
        }
        runs.complete(ownerId, runId, processed, created);
        jdbcTemplate.update("""
                DELETE FROM public.portfolio_position_snapshot_staging
                WHERE owner_id = ? AND portfolio_id = ? AND run_id = ?
                """, ownerId, portfolioId, runId);
        return new PublicationResult(processed, created, unchanged);
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void discard(UUID ownerId, UUID portfolioId, UUID runId) {
        jdbcTemplate.update("""
                DELETE FROM public.portfolio_position_snapshot_staging
                WHERE owner_id = ? AND portfolio_id = ? AND run_id = ?
                """, ownerId, portfolioId, runId);
    }

    private boolean publishOne(UUID ownerId, UUID portfolioId, UUID runId, int calculationVersion,
            Instant calculatedAt, DailyPositionSnapshot daily) {
        var latest = versionRepository
                .findTopByPortfolioIdAndInstrumentIdAndReferenceDateOrderByVersionNumberDesc(
                        portfolioId, daily.instrumentId(), daily.referenceDate());
        String fingerprint = fingerprint(daily);
        if (latest.isPresent() && latest.get().getSourceFingerprint().equals(fingerprint)) {
            return false;
        }

        int versionNumber = latest.map(value -> value.getVersionNumber() + 1).orElse(1);
        PortfolioPositionSnapshotType type = latest.isPresent()
                ? PortfolioPositionSnapshotType.RESTATED : PortfolioPositionSnapshotType.ORIGINAL;
        UUID supersedesId = latest.map(value -> value.getId()).orElse(null);
        Map<String, Object> source = new LinkedHashMap<>();
        source.put("fingerprintVersion", 2);
        source.put("sourceEventCount", daily.sourceEventCount());
        source.put("lastSourceEventId", daily.lastSourceEventId() == null ? null : daily.lastSourceEventId().toString());
        source.put("sourceEventFingerprint", daily.sourceEventFingerprint());
        source.put("reconstruction", "historical-position-engine");
        source.put("interestIncomeReceived", daily.interestIncomeReceived().toPlainString());
        source.put("principalReturned", daily.principalReturned().toPlainString());
        source.put("otherCashDistributionsReceived", daily.otherCashDistributionsReceived().toPlainString());
        source.put("priceObservationId", daily.priceObservationId() == null
                ? null : daily.priceObservationId().toString());
        source.put("priceReferenceDate", daily.priceReferenceDate() == null
                ? null : daily.priceReferenceDate().toString());
        source.put("priceSource", daily.priceSource());
        source.put("priceEffectiveAt", daily.priceEffectiveAt() == null
                ? null : daily.priceEffectiveAt().toString());
        source.put("priceRecordedAt", daily.priceRecordedAt() == null
                ? null : daily.priceRecordedAt().toString());

        PortfolioPositionSnapshotVersion version = new PortfolioPositionSnapshotVersion(
                portfolioId, daily.instrumentId(), daily.referenceDate(), versionNumber, type,
                daily.quantity(), daily.averageCost(), daily.costBasis(), daily.closingPrice(),
                daily.marketValue(), daily.realizedPnl(), daily.unrealizedPnl(),
                daily.purchaseAmount(), daily.saleAmount(), daily.cashDistributionsReceivedAmount(),
                daily.currency(), calculationVersion, runId, calculatedAt, supersedesId,
                source, fingerprint, daily.qualityStatus(), daily.priceObservationId(),
                daily.priceSource(), daily.closingPrice(),
                daily.closingPrice() == null ? null : daily.currency(),
                daily.priceEffectiveAt(), daily.priceRecordedAt(),
                null, null, null, null, null, null, null);
        snapshotService.publishVersion(ownerId, version);
        return true;
    }

    private String fingerprint(DailyPositionSnapshot value) {
        String canonical = String.join("|",
                value.instrumentId().toString(),
                value.referenceDate().toString(),
                value.currency(),
                value.quantity().toPlainString(),
                value.averageCost().toPlainString(),
                value.costBasis().toPlainString(),
                decimal(value.closingPrice()),
                decimal(value.marketValue()),
                value.realizedPnl().toPlainString(),
                decimal(value.unrealizedPnl()),
                value.purchaseAmount().toPlainString(),
                value.saleAmount().toPlainString(),
                value.interestIncomeReceived().toPlainString(),
                value.principalReturned().toPlainString(),
                value.otherCashDistributionsReceived().toPlainString(),
                value.cashDistributionsReceivedAmount().toPlainString(),
                value.priceObservationId() == null ? "NO_PRICE" : value.priceObservationId().toString(),
                value.priceSource() == null ? "" : value.priceSource(),
                value.priceReferenceDate() == null ? "" : value.priceReferenceDate().toString(),
                value.priceEffectiveAt() == null ? "" : value.priceEffectiveAt().toString(),
                value.priceRecordedAt() == null ? "" : value.priceRecordedAt().toString(),
                value.qualityStatus().name(),
                Integer.toString(value.sourceEventCount()),
                value.lastSourceEventId() == null ? "NO_SOURCE_EVENT" : value.lastSourceEventId().toString(),
                value.sourceEventFingerprint());
        try {
            return HexFormat.of().formatHex(
                    MessageDigest.getInstance("SHA-256").digest(canonical.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException("SHA-256 is not available", impossible);
        }
    }

    private String decimal(java.math.BigDecimal value) {
        return value == null ? "NULL" : value.toPlainString();
    }

    private record StagedRow(UUID instrumentId, java.time.LocalDate referenceDate, String snapshotData) {\n    }\n\n    public record PublicationResult(int processed, int createdVersions, int unchanged) {
    }

    /** Mutable bounded buffer intended to be used by one reconstruction worker. */
    public static final class BoundedConsumer implements java.util.function.Consumer<DailyPositionSnapshot> {
        private final UUID ownerId;
        private final UUID portfolioId;
        private final UUID runId;
        private final HistoricalSnapshotBatchPublisher publisher;
        private final java.util.function.BiConsumer<Integer, Integer> progressListener;
        private final List<DailyPositionSnapshot> batch = new ArrayList<>(DEFAULT_BATCH_SIZE);
        private int processed;

        public BoundedConsumer(UUID ownerId, UUID portfolioId, UUID runId,
                HistoricalSnapshotBatchPublisher publisher) {
            this(ownerId, portfolioId, runId, publisher, (processed, created) -> { });
        }

        public BoundedConsumer(UUID ownerId, UUID portfolioId, UUID runId,
                HistoricalSnapshotBatchPublisher publisher,
                java.util.function.BiConsumer<Integer, Integer> progressListener) {
            this.ownerId = ownerId;
            this.portfolioId = portfolioId;
            this.runId = runId;
            this.publisher = publisher;
            this.progressListener = progressListener;
        }

        @Override
        public void accept(DailyPositionSnapshot snapshot) {
            batch.add(snapshot);
            if (batch.size() >= DEFAULT_BATCH_SIZE) flush();
        }

        public void flush() {
            if (batch.isEmpty()) return;
            int size = batch.size();
            publisher.stage(ownerId, portfolioId, runId, List.copyOf(batch));
            processed += size;
            batch.clear();
            progressListener.accept(processed, 0);
        }

        public int processed() {
            return processed;
        }
    }
}
