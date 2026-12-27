package com.bracco.ledgerflow.marketdata.cvm;

import com.bracco.ledgerflow.instrument.InstrumentPriceAlreadyExistsException;
import com.bracco.ledgerflow.instrument.InstrumentPriceRepository;
import com.bracco.ledgerflow.instrument.InstrumentPriceService;
import com.bracco.ledgerflow.instrument.InvestmentInstrument;
import com.bracco.ledgerflow.instrument.InvestmentInstrumentRepository;
import com.bracco.ledgerflow.instrument.PriceOrigin;
import com.bracco.ledgerflow.instrument.PriceType;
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
import java.util.function.Function;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.JsonNode;

@Service
public class CvmFundMarketDataService {

    private static final Logger log = LoggerFactory.getLogger(CvmFundMarketDataService.class);
    private static final String SOURCE_PREFIX = "CVM_";
    private static final String DEFAULT_METADATA_URL =
            "https://dados.cvm.gov.br/api/3/action/package_show?id=fi-doc-inf_diario";
    private static final DateTimeFormatter RESOURCE_VERSION = DateTimeFormatter.ofPattern("yyyyMMddHHmmss");

    private final RestClient restClient;
    private final CvmFundDailyZipParser parser;
    private final InvestmentInstrumentRepository instrumentRepository;
    private final InstrumentPriceRepository priceRepository;
    private final InstrumentPriceService priceService;
    private final String metadataUrl;

    public CvmFundMarketDataService(
            CvmFundDailyZipParser parser,
            InvestmentInstrumentRepository instrumentRepository,
            InstrumentPriceRepository priceRepository,
            InstrumentPriceService priceService,
            @Value("${app.market-data.cvm.metadata-url:" + DEFAULT_METADATA_URL + "}") String metadataUrl) {
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(Duration.ofSeconds(10));
        requestFactory.setReadTimeout(Duration.ofSeconds(120));
        this.restClient = RestClient.builder().requestFactory(requestFactory).build();
        this.parser = parser;
        this.instrumentRepository = instrumentRepository;
        this.priceRepository = priceRepository;
        this.priceService = priceService;
        this.metadataUrl = metadataUrl;
    }

    public CvmFundSyncResult syncRecentMonths() {
        List<InvestmentInstrument> registeredFunds =
                instrumentRepository.findAllByNormalizedCodeStartingWith("cvm-");
        if (registeredFunds.isEmpty()) {
            log.info("CVM Informe Diário sync skipped: no instruments with CVM- codes are registered");
            return new CvmFundSyncResult(0, 0, 0, 0, 0, 0);
        }

        Map<String, InvestmentInstrument> instruments = registeredFunds.stream()
                .collect(Collectors.toMap(
                        instrument -> instrument.getNormalizedCode(),
                        Function.identity(),
                        (first, ignored) -> first));

        List<CvmResource> resources = findLatestResources();
        int rowsFound = 0;
        int imported = 0;
        int unchanged = 0;
        int duplicates = 0;
        int skipped = 0;

        for (CvmResource resource : resources) {
            byte[] zipBytes = restClient.get().uri(resource.url()).retrieve().body(byte[].class);
            if (zipBytes == null || zipBytes.length == 0) {
                throw new IllegalStateException("CVM Informe Diário ZIP resource is empty: " + resource.url());
            }

            List<CvmFundDailyQuote> quotes = parser.parse(zipBytes, instruments.keySet());
            rowsFound += quotes.size();
            String versionedSource = SOURCE_PREFIX + RESOURCE_VERSION
                    .withZone(ZoneOffset.UTC).format(resource.lastModified());
            for (CvmFundDailyQuote quote : quotes) {
                InvestmentInstrument instrument = instruments.get(quote.instrumentCode().toLowerCase(Locale.ROOT));
                if (instrument == null) {
                    skipped++;
                    continue;
                }
                Instant effectiveAt = quote.referenceDate().atStartOfDay().toInstant(ZoneOffset.UTC);
                if (priceRepository.existsByInstrumentIdAndSourceStartingWithAndEffectiveAtAndPrice(
                        instrument.getId(), SOURCE_PREFIX, effectiveAt, quote.nav())) {
                    unchanged++;
                    continue;
                }

                String providerReference = resource.resourceId() + "|" + quote.instrumentCode()
                        + "|" + quote.referenceDate();
                try {
                    priceService.importProviderPrice(
                            instrument.getId(),
                            quote.nav(),
                            "BRL",
                            versionedSource,
                            providerReference,
                            PriceOrigin.OFFICIAL_PROVIDER,
                            PriceType.NAV,
                            "CVM Informe Diario VL_QUOTA (administrator-reported NAV)",
                            effectiveAt,
                            resource.lastModified());
                    imported++;
                } catch (InstrumentPriceAlreadyExistsException exception) {
                    duplicates++;
                }
            }
        }

        CvmFundSyncResult result = new CvmFundSyncResult(
                resources.size(), rowsFound, imported, unchanged, duplicates, skipped);
        log.info("CVM fund NAV sync completed: months={}, rows={}, imported={}, unchanged={}, duplicates={}, skipped={}",
                result.monthsProcessed(), result.rowsFound(), result.imported(), result.unchanged(),
                result.duplicates(), result.skipped());
        return result;
    }

    private List<CvmResource> findLatestResources() {
        JsonNode metadata = restClient.get().uri(metadataUrl).retrieve().body(JsonNode.class);
        if (metadata == null || !metadata.path("success").asBoolean()) {
            throw new IllegalStateException("CVM did not return valid Informe Diário dataset metadata");
        }
        JsonNode resources = metadata.path("result").path("resources");
        if (resources == null || !resources.isArray()) {
            throw new IllegalStateException("CVM Informe Diário dataset has no resource list");
        }

        List<CvmResource> candidates = new ArrayList<>();
        for (JsonNode resource : resources) {
            if (!"ZIP".equalsIgnoreCase(resource.path("format").asString(""))) {
                continue;
            }
            String url = resource.path("url").asString("");
            String resourceId = resource.path("id").asString("");
            if (url.isBlank() || resourceId.isBlank()) {
                continue;
            }
            URI uri = URI.create(url);
            if (!"https".equalsIgnoreCase(uri.getScheme())
                    || !"dados.cvm.gov.br".equalsIgnoreCase(uri.getHost())) {
                throw new IllegalStateException("Unexpected host in CVM ZIP resource URL");
            }
            String fileName = uri.getPath().substring(uri.getPath().lastIndexOf('/') + 1);
            if (!fileName.matches("inf_diario_fi_\\d{6}\\.zip")) {
                continue;
            }
            YearMonth month = YearMonth.parse(fileName.substring("inf_diario_fi_".length(), 6 + "inf_diario_fi_".length()),
                    DateTimeFormatter.ofPattern("uuuuMM"));
            String modified = resource.path("last_modified").asString("");
            Instant lastModified = modified.isBlank()
                    ? Instant.now()
                    : LocalDateTime.parse(modified, DateTimeFormatter.ISO_LOCAL_DATE_TIME).toInstant(ZoneOffset.UTC);
            candidates.add(new CvmResource(resourceId, url, month, lastModified));
        }

        return candidates.stream()
                .sorted(Comparator.comparing(CvmResource::month).reversed())
                .limit(2)
                .toList();
    }

    private record CvmResource(String resourceId, String url, YearMonth month, Instant lastModified) {
    }
}
