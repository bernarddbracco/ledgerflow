package com.bracco.ledgerflow.marketdata.provider.b3;

import com.bracco.ledgerflow.marketdata.domain.MarketDataCatalogService;
import com.bracco.ledgerflow.marketdata.domain.MarketDataImportRunService;
import com.bracco.ledgerflow.marketdata.domain.MarketPriceImportService;
import java.net.URI;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

/** Imports official B3 COTAHIST yearly and daily ZIP files. */
@Service
public class B3CotahistMarketDataAdapter {

    private static final Logger log = LoggerFactory.getLogger(B3CotahistMarketDataAdapter.class);
    private static final String PROVIDER = "B3_COTAHIST";
    private static final String DEFAULT_BASE_URL = "https://bvmf.bmfbovespa.com.br/InstDados/SerHist";
    private static final ZoneId MARKET_ZONE = ZoneId.of("America/Sao_Paulo");

    private final RestClient client;
    private final B3CotahistParser parser;
    private final MarketDataCatalogService catalog;
    private final MarketPriceImportService prices;
    private final MarketDataImportRunService importRuns;
    private final String baseUrl;

    public B3CotahistMarketDataAdapter(B3CotahistParser parser, MarketDataCatalogService catalog,
            MarketPriceImportService prices, MarketDataImportRunService importRuns,
            @Value("${app.market-data.b3-cotahist.base-url:" + DEFAULT_BASE_URL + "}") String baseUrl) {
        var factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(20));
        factory.setReadTimeout(Duration.ofSeconds(180));
        this.client = RestClient.builder().requestFactory(factory).build();
        this.parser = parser;
        this.catalog = catalog;
        this.prices = prices;
        this.importRuns = importRuns;
        this.baseUrl = baseUrl.replaceAll("/+$", "");
    }

    public B3CotahistImportResult importYear(int year, String requestedBy) {
        if (year < 1986 || year > LocalDate.now().getYear()) {
            throw new IllegalArgumentException("B3 COTAHIST year must be between 1986 and the current year");
        }
        String fileName = "COTAHIST_A" + year + ".ZIP";
        return importArchive(fileName, "YEARLY_COTAHIST", requestedBy, Map.of("year", Integer.toString(year)), Set.of());
    }

    public B3CotahistImportResult importYear(int year, Set<String> tickers, String requestedBy) {
        if (year < 1986 || year > LocalDate.now().getYear()) {
            throw new IllegalArgumentException("B3 COTAHIST year must be between 1986 and the current year");
        }
        String fileName = "COTAHIST_A" + year + ".ZIP";
        Set<String> filter = tickers == null ? Set.of() : tickers.stream().map(value -> value.toUpperCase(Locale.ROOT)).collect(java.util.stream.Collectors.toUnmodifiableSet());
        return importArchive(fileName, "YEARLY_COTAHIST", requestedBy, Map.of("year", Integer.toString(year), "tickers", String.join(",", filter)), filter);
    }

    public B3CotahistImportResult importDaily(LocalDate date, String requestedBy) {
        if (date.isAfter(LocalDate.now())) throw new IllegalArgumentException("B3 COTAHIST date cannot be in the future");
        String fileName = "COTAHIST_D" + date.format(java.time.format.DateTimeFormatter.ofPattern("ddMMyyyy")) + ".ZIP";
        return importArchive(fileName, "DAILY_COTAHIST", requestedBy, Map.of("date", date.toString()), Set.of());
    }

    private B3CotahistImportResult importArchive(String fileName, String importType,
            String requestedBy, Map<String, String> parameters, Set<String> tickers) {
        UUID runId = importRuns.start(PROVIDER, importType, parameters, requestedBy);
        long[] counters = new long[4]; // inserted, updated, skipped, failed
        try {
            String url = baseUrl + "/" + fileName;
            URI uri = URI.create(url);
            if (!"https".equalsIgnoreCase(uri.getScheme())
                    || !("bvmf.bmfbovespa.com.br".equalsIgnoreCase(uri.getHost())
                    || "www.b3.com.br".equalsIgnoreCase(uri.getHost()))) {
                throw new IllegalStateException("Unexpected host in B3 COTAHIST download URL");
            }
            byte[] archive = client.get().uri(uri).retrieve().body(byte[].class);
            if (archive == null || archive.length == 0) {
                throw new IllegalStateException("B3 COTAHIST archive is empty: " + fileName);
            }
            long received = parser.parseZip(archive, quote -> {
                try {
                    String ticker = quote.ticker().toUpperCase(Locale.ROOT);
                    if (!tickers.isEmpty() && !tickers.contains(ticker)) return;
                    String instrumentType = "12".equals(quote.bdiCode()) ? "REAL_ESTATE_FUND"
                            : quote.specification().toUpperCase(Locale.ROOT).contains("ETF") ? "ETF" : "EQUITY";
                    String canonicalKey = "BR:B3:" + ticker;
                    var instrument = catalog.resolveInstrument(
                            canonicalKey, instrumentType,
                            quote.issuerName().isBlank() ? ticker : quote.issuerName() + " (" + ticker + ")",
                            quote.currency(), quote.isin(), PROVIDER, "TICKER", ticker, null, null);
                    String sourceKey = ticker + "|" + quote.referenceDate() + "|" + quote.marketType()
                            + "|" + quote.bdiCode();
                    var outcome = prices.importPrice(
                            instrument.getId(), PROVIDER, sourceKey,
                            quote.isin() == null ? ticker : ticker + "|" + quote.isin(),
                            quote.closingPrice(), quote.currency(), "CLOSE",
                            "B3 COTAHIST official closing price; unadjusted; quotation factor applied",
                            quote.referenceDate().atStartOfDay(MARKET_ZONE).toInstant(), Instant.now());
                    switch (outcome) {
                        case CREATED -> counters[0]++;
                        case UPDATED -> counters[1]++;
                        case UNCHANGED -> counters[2]++;
                    }
                } catch (RuntimeException exception) {
                    counters[3]++;
                    log.warn("B3 COTAHIST record import failed: ticker={}, date={}",
                            quote.ticker(), quote.referenceDate(), exception);
                }
            });
            importRuns.complete(runId, received, counters[0], counters[1], counters[2], counters[3]);
            log.info("B3 COTAHIST import completed: runId={}, file={}, received={}, inserted={}, updated={}, skipped={}, failed={}",
                    runId, fileName, received, counters[0], counters[1], counters[2], counters[3]);
            return new B3CotahistImportResult(runId, received, counters[0], counters[1], counters[2], counters[3]);
        } catch (RuntimeException exception) {
            importRuns.fail(runId, exception.getMessage());
            throw exception;
        }
    }

    public record B3CotahistImportResult(UUID runId, long recordsReceived, long recordsInserted,
            long recordsUpdated, long recordsSkipped, long recordsFailed) {}
}
