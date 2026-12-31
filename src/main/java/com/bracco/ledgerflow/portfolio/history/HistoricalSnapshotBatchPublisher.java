package com.bracco.ledgerflow.portfolio.history;

import com.bracco.ledgerflow.portfolio.PortfolioPositionSnapshotType;
import com.bracco.ledgerflow.portfolio.PortfolioPositionSnapshotVersion;
import com.bracco.ledgerflow.portfolio.PortfolioPositionSnapshotVersionRepository;
import com.bracco.ledgerflow.portfolio.PortfolioPositionSnapshotService;
import com.bracco.ledgerflow.portfolio.PortfolioSnapshotQualityStatus;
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
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Publishes bounded groups of reconstructed daily positions in independent
 * transactions. The reconstruction reader can therefore keep its consistent,
 * read-only source transaction while every published batch is atomic.
 */
@Service
public class HistoricalSnapshotBatchPublisher {
    public static final int DEFAULT_BATCH_SIZE = 100;

    private final PortfolioPositionSnapshotService snapshotService;
    private final PortfolioPositionSnapshotVersionRepository versionRepository;

    public HistoricalSnapshotBatchPublisher(
            PortfolioPositionSnapshotService snapshotService,
            PortfolioPositionSnapshotVersionRepository versionRepository) {
        this.snapshotService = snapshotService;
        this.versionRepository = versionRepository;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public PublicationResult publish(
            UUID ownerId,
            UUID portfolioId,
            UUID runId,
            int calculationVersion,
            List<DailyPositionSnapshot> snapshots) {
        if (ownerId == null || portfolioId == null || runId == null
                || calculationVersion <= 0 || snapshots == null) {
            throw new IllegalArgumentException("Snapshot publication request is invalid");
        }

        int created = 0;
        int unchanged = 0;
        Instant calculatedAt = Instant.now();
        for (DailyPositionSnapshot daily : snapshots) {
            var latest = versionRepository
                    .findTopByPortfolioIdAndInstrumentIdAndReferenceDateOrderByVersionNumberDesc(
                            portfolioId, daily.instrumentId(), daily.referenceDate());
            String fingerprint = fingerprint(daily);
            if (latest.isPresent() && latest.get().getSourceFingerprint().equals(fingerprint)) {
                unchanged++;
                continue;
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
            created++;
        }
        return new PublicationResult(snapshots.size(), created, unchanged);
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

    public record PublicationResult(int processed, int createdVersions, int unchanged) {
    }

    /** Mutable bounded buffer intended to be used by one reconstruction worker. */
    public static final class BoundedConsumer implements java.util.function.Consumer<DailyPositionSnapshot> {
        private final UUID ownerId;
        private final UUID portfolioId;
        private final UUID runId;
        private final int calculationVersion;
        private final HistoricalSnapshotBatchPublisher publisher;
        private final java.util.function.BiConsumer<Integer, Integer> progressListener;
        private final List<DailyPositionSnapshot> batch = new ArrayList<>(DEFAULT_BATCH_SIZE);
        private int processed;
        private int created;
        private int unchanged;

        public BoundedConsumer(UUID ownerId, UUID portfolioId, UUID runId, int calculationVersion,
                HistoricalSnapshotBatchPublisher publisher) {
            this(ownerId, portfolioId, runId, calculationVersion, publisher, (processed, created) -> { });
        }

        public BoundedConsumer(UUID ownerId, UUID portfolioId, UUID runId, int calculationVersion,
                HistoricalSnapshotBatchPublisher publisher,
                java.util.function.BiConsumer<Integer, Integer> progressListener) {
            this.ownerId = ownerId;
            this.portfolioId = portfolioId;
            this.runId = runId;
            this.calculationVersion = calculationVersion;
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
            PublicationResult result = publisher.publish(ownerId, portfolioId, runId, calculationVersion,
                    List.copyOf(batch));
            processed += result.processed();
            created += result.createdVersions();
            unchanged += result.unchanged();
            batch.clear();
            progressListener.accept(processed, created);
        }

        public PublicationResult result() {
            return new PublicationResult(processed, created, unchanged);
        }
    }
}
