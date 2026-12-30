package com.bracco.ledgerflow.marketdata.provider.cvm;

import com.bracco.ledgerflow.marketdata.domain.MarketDataImportRunService;
import java.net.URI;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.JsonNode;

/** Indexes official CVM fund-document datasets and their resources for later download/extraction. */
@Service
public class CvmFundDocumentCatalogImportService {

    private static final String DEFAULT_CKAN_BASE = "https://dados.cvm.gov.br/api/3/action/package_show?id=";
    private static final Map<String, String> DATASETS = new LinkedHashMap<>();

    static {
        DATASETS.put("fi-doc-inf_diario", "INFORME_DIARIO");
        DATASETS.put("fi-doc-lamina", "LAMINA");
        DATASETS.put("fi-doc-perfil_mensal", "PERFIL_MENSAL");
        DATASETS.put("fi-doc-eventual", "EVENTUAL");
        DATASETS.put("fi-doc-balancete", "BALANCETE");
        DATASETS.put("fi-doc-entrega", "ENTREGA");
        DATASETS.put("fi-doc-extrato", "EXTRATO");
        DATASETS.put("fi-doc-cda", "CDA");
    }

    private final RestClient client;
    private final JdbcTemplate jdbc;
    private final MarketDataImportRunService importRuns;
    private final String ckanBase;

    public CvmFundDocumentCatalogImportService(JdbcTemplate jdbc, MarketDataImportRunService importRuns,
            @Value("${app.market-data.cvm.ckan-package-url:" + DEFAULT_CKAN_BASE + "}") String ckanBase) {
        var factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(15));
        factory.setReadTimeout(Duration.ofSeconds(90));
        this.client = RestClient.builder().requestFactory(factory).build();
        this.jdbc = jdbc;
        this.importRuns = importRuns;
        this.ckanBase = ckanBase;
    }

    public DocumentCatalogResult importResourceCatalog(String requestedBy) {
        UUID runId = importRuns.start("CVM", "FUND_DOCUMENT_CATALOG",
                Map.of("datasets", String.join(",", DATASETS.keySet()),
                        "scope", "official_resource_metadata_only"), requestedBy);
        long received = 0;
        long stored = 0;
        long failed = 0;
        for (var dataset : DATASETS.entrySet()) {
            try {
                JsonNode metadata = client.get().uri(ckanBase + dataset.getKey()).retrieve().body(JsonNode.class);
                if (metadata == null || !metadata.path("success").asBoolean()) {
                    throw new IllegalStateException("CVM dataset metadata unavailable: " + dataset.getKey());
                }
                JsonNode resources = metadata.path("result").path("resources");
                if (!resources.isArray()) throw new IllegalStateException("Dataset has no resource list: " + dataset.getKey());
                for (JsonNode resource : resources) {
                    String url = resource.path("url").asString("");
                    if (url.isBlank()) continue;
                    URI uri = URI.create(url);
                    if (!"https".equalsIgnoreCase(uri.getScheme())
                            || !"dados.cvm.gov.br".equalsIgnoreCase(uri.getHost())) {
                        throw new IllegalStateException("Unexpected host in CVM document resource URL");
                    }
                    received++;
                    String title = resource.path("name").asString(dataset.getValue());
                    String format = resource.path("format").asString("");
                    jdbc.update("""
                            INSERT INTO cvm_fund_documents
                            (id, dataset_id, cvm_entity_type, document_type, document_title,
                             original_url, content_type, extraction_status, source_metadata, imported_at)
                            VALUES (?, ?, 'UNKNOWN', ?, ?, ?, ?, 'PENDING', ?::jsonb, CURRENT_TIMESTAMP)
                            ON CONFLICT (dataset_id, original_url) DO UPDATE SET
                              document_type=EXCLUDED.document_type,
                              document_title=EXCLUDED.document_title,
                              content_type=EXCLUDED.content_type,
                              source_metadata=EXCLUDED.source_metadata,
                              imported_at=CURRENT_TIMESTAMP
                            """, UUID.randomUUID(), dataset.getKey(), dataset.getValue(),
                            title.length() > 500 ? title.substring(0, 500) : title,
                            url, format, resource.toString());
                    stored++;
                    if (received % 50 == 0) {
                        importRuns.progress(runId, received, stored, 0, 0, failed);
                    }
                }
            } catch (RuntimeException exception) {
                failed++;
            }
            importRuns.progress(runId, received, stored, 0, 0, failed);
        }
        String summary = failed == 0 ? null : failed + " CVM document dataset(s) failed metadata retrieval.";
        importRuns.complete(runId, received, stored, 0, 0, failed, summary);
        return new DocumentCatalogResult(runId, DATASETS.size(), received, stored, failed);
    }

    public record DocumentCatalogResult(UUID runId, int datasetsChecked, long resourcesReceived,
            long resourcesStored, long datasetsFailed) {}
}
