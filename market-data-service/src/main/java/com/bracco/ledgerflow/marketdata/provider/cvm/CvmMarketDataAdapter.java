package com.bracco.ledgerflow.marketdata.provider.cvm;

import com.bracco.ledgerflow.marketdata.domain.MarketDataCatalogService;
import com.bracco.ledgerflow.marketdata.domain.MarketDataImportRunService;
import com.bracco.ledgerflow.marketdata.domain.MarketDataIndicatorImportService;
import com.bracco.ledgerflow.marketdata.domain.MarketPriceImportService;
import java.net.URI;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.JsonNode;

/** Imports daily NAV and net-asset observations from the official CVM open-data dataset. */
@Service
public class CvmMarketDataAdapter {

    private static final Logger log = LoggerFactory.getLogger(CvmMarketDataAdapter.class);
    private static final String PROVIDER = "CVM";
    private static final String DEFAULT_METADATA_URL =
            "https://dados.cvm.gov.br/api/3/action/package_show?id=fi-doc-inf_diario";
    private static final DateTimeFormatter RESOURCE_MONTH = DateTimeFormatter.ofPattern("uuuuMM");

    private final RestClient client;
    private final CvmDailyZipParser parser;
    private final MarketDataCatalogService catalog;
    private final CvmDailyQuoteIdentityResolver identityResolver;
    private final MarketPriceImportService prices;
    private final MarketDataIndicatorImportService indicators;
    private final MarketDataImportRunService importRuns;
    private final String metadataUrl;

    public CvmMarketDataAdapter(CvmDailyZipParser parser, MarketDataCatalogService catalog,
            CvmDailyQuoteIdentityResolver identityResolver, MarketPriceImportService prices,
            MarketDataIndicatorImportService indicators,
            MarketDataImportRunService importRuns,
            @Value("${app.market-data.cvm.metadata-url:" + DEFAULT_METADATA_URL + "}") String metadataUrl) {
        var factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(15));
        factory.setReadTimeout(Duration.ofSeconds(120));
        this.client = RestClient.builder().requestFactory(factory).build();
        this.parser = parser;
        this.catalog = catalog;
        this.identityResolver = identityResolver;
        this.prices = prices;
        this.indicators = indicators;
        this.importRuns = importRuns;
        this.metadataUrl = metadataUrl;
    }

    public CvmImportResult importLatest(String requestedBy) {
        UUID runId = importRuns.start(PROVIDER, "FUND_DAILY_NAV",
                Map.of("dataset", "fi-doc-inf_diario", "months", "2"), requestedBy);
        long received = 0, inserted = 0, updated = 0, skipped = 0, failed = 0;
        try {
            List<CvmResource> resources = latestResources();
            for (CvmResource resource : resources) {
                try {
                    byte[] zip = client.get().uri(resource.url()).retrieve().body(byte[].class);
                    if (zip == null || zip.length == 0) {
                        throw new IllegalStateException("CVM daily ZIP resource is empty: " + resource.url());
                    }
                    List<CvmDailyFundQuote> quotes = parser.parseLatestDay(zip);
                    received += quotes.size();
                    long processedInResource = 0;
                    for (CvmDailyFundQuote quote : quotes) {
                        try {
                            CvmDailyQuoteIdentityResolver.RegisteredIdentity identity =
                                    identityResolver.resolve(quote);
                            String externalId = identity.entityId();
                            var instrument = catalog.resolveInstrument(
                                    identity.canonicalKey(), identity.instrumentType(), identity.name(),
                                    "BRL", null, PROVIDER, identity.identifierType(), externalId, null, null);
                            String sourceKey = identity.identifierType() + ":" + externalId
                                    + "|" + quote.referenceDate() + "|VL_QUOTA";
                            var outcome = prices.importPrice(
                                    instrument.getId(), PROVIDER, sourceKey,
                                    identity.entityType() + "|" + externalId + "|" + quote.referenceDate(),
                                    quote.nav(), "BRL", "NAV",
                                    "CVM Informe Diário VL_QUOTA",
                                    quote.referenceDate().atStartOfDay().toInstant(ZoneOffset.UTC),
                                    resource.lastModified());
                            switch (outcome) {
                                case CREATED -> inserted++;
                                case UPDATED -> updated++;
                                case UNCHANGED -> skipped++;
                            }
                            if (quote.netAssets() != null && quote.netAssets().signum() > 0) {
                                var netAssetsOutcome = indicators.importObservation(
                                        PROVIDER,
                                        "BR:CVM:FUND_NET_ASSETS:" + identity.entityType() + ":" + externalId,
                                        "Patrimônio líquido - CVM " + identity.entityType() + " " + externalId,
                                        "BRL", "DAILY", externalId,
                                        quote.referenceDate(), quote.netAssets(),
                                        "CVM Informe Diário VL_PATRIM_LIQ",
                                        resource.lastModified());
                                if (netAssetsOutcome.name().equals("CREATED")) inserted++;
                                else if (netAssetsOutcome.name().equals("UPDATED")) updated++;
                                else skipped++;
                            }
                        } catch (RuntimeException exception) {
                            failed++;
                            log.warn("CVM fund record import failed: entityType={}, cnpj={}, subclass={}, date={}",
                                    quote.entityType(), quote.cnpj(), quote.subclassId(), quote.referenceDate(), exception);
                        }
                        processedInResource++;
                        if (processedInResource % 500 == 0) {
                            importRuns.progress(runId, received, inserted, updated, skipped, failed);
                        }
                    }
                    importRuns.progress(runId, received, inserted, updated, skipped, failed);
                    log.info("CVM daily NAV resource imported: month={}, observations={}",
                            resource.month(), quotes.size());
                } catch (RuntimeException exception) {
                    failed++;
                    log.error("CVM monthly resource failed; continuing with other months: {}",
                            resource.url(), exception);
                }
            }
            importRuns.complete(runId, received, inserted, updated, skipped, failed);
            return new CvmImportResult(runId, received, inserted, updated, skipped, failed);
        } catch (RuntimeException exception) {
            importRuns.fail(runId, exception.getMessage());
            throw exception;
        }
    }

    private List<CvmResource> latestResources() {
        JsonNode metadata = client.get().uri(metadataUrl).retrieve().body(JsonNode.class);
        if (metadata == null || !metadata.path("success").asBoolean()) {
            throw new IllegalStateException("CVM did not return valid Informe Diário dataset metadata");
        }
        JsonNode resources = metadata.path("result").path("resources");
        if (!resources.isArray()) throw new IllegalStateException("CVM dataset has no resource list");
        List<CvmResource> candidates = new ArrayList<>();
        for (JsonNode resource : resources) {
            if (!"ZIP".equalsIgnoreCase(resource.path("format").asString(""))) continue;
            String url = resource.path("url").asString("");
            if (url.isBlank()) continue;
            URI uri = URI.create(url);
            if (!"https".equalsIgnoreCase(uri.getScheme()) || !"dados.cvm.gov.br".equalsIgnoreCase(uri.getHost())) {
                throw new IllegalStateException("Unexpected host in CVM ZIP resource URL");
            }
            String filename = uri.getPath().substring(uri.getPath().lastIndexOf('/') + 1);
            if (!filename.matches("inf_diario_fi_\\d{6}\\.zip")) continue;
            YearMonth month = YearMonth.parse(filename.substring("inf_diario_fi_".length(),
                    "inf_diario_fi_".length() + 6), RESOURCE_MONTH);
            String modified = resource.path("last_modified").asString("");
            Instant lastModified = modified.isBlank() ? Instant.now() : parseTimestamp(modified);
            candidates.add(new CvmResource(url, month, lastModified));
        }
        List<CvmResource> latest = candidates.stream()
                .sorted(Comparator.comparing(CvmResource::month).reversed())
                .limit(2).toList();
        if (latest.isEmpty()) throw new IllegalStateException("CVM did not publish any monthly ZIP resource");
        return latest;
    }

    private Instant parseTimestamp(String value) {
        try {
            return Instant.parse(value);
        } catch (RuntimeException ignored) {
            return LocalDateTime.parse(value, DateTimeFormatter.ISO_LOCAL_DATE_TIME).toInstant(ZoneOffset.UTC);
        }
    }

    private record CvmResource(String url, YearMonth month, Instant lastModified) {}

    public record CvmImportResult(UUID runId, long recordsReceived, long recordsInserted,
            long recordsUpdated, long recordsSkipped, long recordsFailed) {}
}
