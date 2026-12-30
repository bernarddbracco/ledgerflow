package com.bracco.ledgerflow.marketdata.provider.b3;

import com.bracco.ledgerflow.marketdata.domain.MarketDataCatalogService;
import com.bracco.ledgerflow.marketdata.domain.MarketDataImportRunService;
import com.bracco.ledgerflow.marketdata.domain.MarketPriceImportService;
import java.io.InputStream;
import java.time.Instant;
import java.time.ZoneId;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import org.springframework.dao.DataAccessException;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Metrics;
import io.micrometer.core.instrument.Timer;
import org.springframework.beans.factory.annotation.Autowired;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/** Imports an authorized COTAHIST file supplied by an authenticated caller. */
@Service
public class B3CotahistMarketDataAdapter {

    private static final Logger log = LoggerFactory.getLogger(B3CotahistMarketDataAdapter.class);
    private static final String PROVIDER = "B3_COTAHIST";
    private static final ZoneId MARKET_ZONE = ZoneId.of("America/Sao_Paulo");
    private static final Set<String> FIXED_INCOME_BDI_CODES = Set.of("14", "18", "22", "26", "66", "68", "83");

    private final B3CotahistParser parser;
    private final MarketDataCatalogService catalog;
    private final MarketPriceImportService prices;
    private final MarketDataImportRunService importRuns;
    private final MeterRegistry meterRegistry;
    private final Timer recordPersistenceTimer;
    private final Timer importProcessingTimer;

    public B3CotahistMarketDataAdapter(B3CotahistParser parser, MarketDataCatalogService catalog,
            MarketPriceImportService prices, MarketDataImportRunService importRuns) {
        this(parser, catalog, prices, importRuns, Metrics.globalRegistry);
    }

    @Autowired
    public B3CotahistMarketDataAdapter(B3CotahistParser parser, MarketDataCatalogService catalog,
            MarketPriceImportService prices, MarketDataImportRunService importRuns, MeterRegistry meterRegistry) {
        this.parser = parser;
        this.catalog = catalog;
        this.prices = prices;
        this.importRuns = importRuns;
        this.meterRegistry = meterRegistry;
        this.recordPersistenceTimer = Timer.builder("ledgerflow.cotahist.record.persistence")
                .description("Time spent resolving and persisting one accepted COTAHIST record")
                .publishPercentileHistogram()
                .register(meterRegistry);
        this.importProcessingTimer = Timer.builder("ledgerflow.cotahist.import.processing")
                .description("Total COTAHIST parser and persistence execution time")
                .publishPercentileHistogram()
                .register(meterRegistry);
    }

    public UUID startImport(String originalFileName, String requestedBy) {
        String fileName = safeFileName(originalFileName);
        return importRuns.start(PROVIDER, "AUTHORIZED_FILE_UPLOAD",
                Map.of("fileName", fileName, "format", fileName.toLowerCase(Locale.ROOT).endsWith(".zip") ? "ZIP" : "TXT"),
                requestedBy);
    }

    public B3CotahistImportResult importFile(InputStream input, String originalFileName, String requestedBy) {
        return importFile(input, originalFileName, startImport(originalFileName, requestedBy));
    }

    public B3CotahistImportResult importFile(InputStream input, String originalFileName, UUID runId) {
        return importFileInternal(input, originalFileName, runId, true);
    }

    public B3CotahistImportResult importFileForWorker(InputStream input, String originalFileName, UUID runId) {
        return importFileInternal(input, originalFileName, runId, false);
    }

    private B3CotahistImportResult importFileInternal(InputStream input, String originalFileName,
            UUID runId, boolean markFailedImmediately) {
        String fileName = safeFileName(originalFileName);
        long[] counters = new long[5]; // inserted, updated, skipped, failed, parsed
        Instant observedAt = Instant.now();
        Consumer<B3CotahistQuote> importer = quote -> {
            Timer.Sample persistenceSample = Timer.start(meterRegistry);
            try {
                if (quote.isin() == null || quote.isin().isBlank()) {
                    counters[2]++;
                    return;
                }
                String ticker = quote.ticker().toUpperCase(Locale.ROOT);
                String instrumentType = "12".equals(quote.bdiCode()) ? "REAL_ESTATE_FUND"
                        : FIXED_INCOME_BDI_CODES.contains(quote.bdiCode()) ? "FIXED_INCOME"
                        : quote.specification().toUpperCase(Locale.ROOT).contains("ETF") ? "ETF" : "EQUITY";
                var instrument = catalog.resolveInstrument(
                        "BR:B3:" + ticker, instrumentType,
                        quote.issuerName().isBlank() ? ticker : quote.issuerName() + " (" + ticker + ")",
                        quote.currency(), quote.isin(), PROVIDER, "TICKER", ticker, null, null);
                String sourceKey = ticker + "|" + quote.isin() + "|" + quote.referenceDate()
                        + "|" + quote.marketType() + "|" + quote.bdiCode();
                var outcome = prices.importPrice(
                        instrument.getId(), PROVIDER, sourceKey, ticker + "|" + quote.isin(),
                        quote.closingPrice(), quote.currency(), "CLOSE",
                        "B3 COTAHIST PREULT (last trade, cash market, BRL unit quotation)",
                        quote.referenceDate().atStartOfDay(MARKET_ZONE).toInstant(), observedAt);
                switch (outcome) {
                    case CREATED -> counters[0]++;
                    case UPDATED -> counters[1]++;
                    case UNCHANGED -> counters[2]++;
                }
            } catch (DataAccessException exception) {
                // Database failures are transient candidates; let the worker retry the whole idempotent run.
                throw exception;
            } catch (RuntimeException exception) {
                counters[3]++;
                log.warn("B3 COTAHIST record import failed: ticker={}, date={}",
                        quote.ticker(), quote.referenceDate(), exception);
            } finally {
                persistenceSample.stop(recordPersistenceTimer);
                counters[4]++;
                if (counters[4] % 2000 == 0) {
                    try {
                        importRuns.progress(runId, counters[4], counters[0], counters[1], counters[2], counters[3]);
                    } catch (RuntimeException progressException) {
                        // Progress reporting must never interrupt the underlying market-data import.
                        log.warn("Unable to persist COTAHIST progress for run {}", runId, progressException);
                    }
                }
            }
        };

        Timer.Sample processingSample = Timer.start(meterRegistry);
        try {
            long received = parser.parse(input, fileName, importer);
            importRuns.complete(runId, received, counters[0], counters[1], counters[2], counters[3]);
            log.info("B3 COTAHIST authorized file import completed: runId={}, file={}, received={}, inserted={}, updated={}, skipped={}, failed={}",
                    runId, fileName, received, counters[0], counters[1], counters[2], counters[3]);
            return new B3CotahistImportResult(runId, received, counters[0], counters[1], counters[2], counters[3]);
        } catch (Exception exception) {
            meterRegistry.counter("ledgerflow.cotahist.processing.failures").increment();
            if (markFailedImmediately) {
                importRuns.fail(runId, exception.getMessage());
            }
            throw new IllegalStateException("Unable to import authorized B3 COTAHIST file", exception);
        } finally {
            meterRegistry.counter("ledgerflow.cotahist.records", "outcome", "inserted").increment(counters[0]);
            meterRegistry.counter("ledgerflow.cotahist.records", "outcome", "updated").increment(counters[1]);
            meterRegistry.counter("ledgerflow.cotahist.records", "outcome", "skipped").increment(counters[2]);
            meterRegistry.counter("ledgerflow.cotahist.records", "outcome", "failed").increment(counters[3]);
            processingSample.stop(importProcessingTimer);
        }
    }

    private String safeFileName(String originalFileName) {
        return originalFileName == null || originalFileName.isBlank()
                ? "authorized-cotahist-file" : java.nio.file.Path.of(originalFileName).getFileName().toString();
    }

    public record B3CotahistImportResult(UUID runId, long recordsReceived, long recordsInserted,
            long recordsUpdated, long recordsSkipped, long recordsFailed) {}
}
