package com.bracco.ledgerflow.marketdata.provider.cvm;

import com.bracco.ledgerflow.marketdata.domain.MarketDataImportRunService;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.jdbc.core.BatchPreparedStatementSetter;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

/** Imports the complete CVM fund/class/subclass catalogue into Market Data only. */
@Service
public class CvmFundCatalogImportService {

    private static final Logger log = LoggerFactory.getLogger(CvmFundCatalogImportService.class);
    private static final String DEFAULT_METADATA_URL =
            "https://dados.cvm.gov.br/api/3/action/package_show?id=fi-cad";
    private static final int BATCH_SIZE = 500;

    private final RestClient client;
    private final CvmFundCatalogArchiveParser parser;
    private final JdbcTemplate jdbc;
    private final MarketDataImportRunService importRuns;
    private final String metadataUrl;

    public CvmFundCatalogImportService(CvmFundCatalogArchiveParser parser, JdbcTemplate jdbc,
            MarketDataImportRunService importRuns,
            @Value("${app.market-data.cvm.catalog-metadata-url:" + DEFAULT_METADATA_URL + "}") String metadataUrl) {
        var factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(15));
        factory.setReadTimeout(Duration.ofSeconds(180));
        this.client = RestClient.builder().requestFactory(factory).build();
        this.parser = parser;
        this.jdbc = jdbc;
        this.importRuns = importRuns;
        this.metadataUrl = metadataUrl;
    }

    public CatalogImportResult importComplete(String requestedBy) {
        UUID runId = importRuns.start("CVM", "FUND_CATALOG",
                Map.of("dataset", "fi-cad", "scope", "all_funds_classes_subclasses",
                        "statuses", "active_and_inactive", "processing", "streaming", "batchSize", BATCH_SIZE),
                requestedBy);
        Path archive = null;
        try {
            CvmArchiveResource resource = findCatalogResource();
            Path archiveFile = Files.createTempFile("ledgerflow-cvm-catalog-", ".zip");
            archive = archiveFile;
            client.get().uri(resource.url()).exchange((request, response) -> {
                if (!response.getStatusCode().is2xxSuccessful()) {
                    throw new IllegalStateException("CVM catalogue download failed with HTTP "
                            + response.getStatusCode().value());
                }
                try (InputStream body = response.getBody()) {
                    Files.copy(body, archiveFile, StandardCopyOption.REPLACE_EXISTING);
                } catch (IOException exception) {
                    throw new UncheckedIOException("Unable to write downloaded CVM catalogue ZIP", exception);
                }
                return null;
            });
            if (Files.size(archive) == 0) {
                throw new IllegalStateException("CVM fund catalogue ZIP is empty");
            }

            CvmFundCatalogArchiveParser.CatalogCounts counts = parser.countRecords(archive);
            long total = counts.total();
            ImportProgress progress = new ImportProgress();
            importRuns.progress(runId, total, 0, 0, 0, 0);

            int funds = Math.toIntExact(importFunds(archive, resource, runId, total, progress));
            int classes = Math.toIntExact(importClasses(archive, resource, runId, total, progress));
            int subclasses = Math.toIntExact(importSubclasses(archive, resource, runId, total, progress));

            jdbc.execute("SELECT refresh_cvm_fund_operational_rules()");
            importRuns.complete(runId, progress.processed, progress.processed, 0, 0, 0);
            log.info("CVM full catalogue imported: funds={}, classes={}, subclasses={}", funds, classes, subclasses);
            return new CatalogImportResult(runId, funds, classes, subclasses);
        } catch (IOException exception) {
            importRuns.fail(runId, exception.getMessage());
            throw new IllegalStateException("Unable to download or stage CVM catalogue archive", exception);
        } catch (RuntimeException exception) {
            importRuns.fail(runId, exception.getMessage());
            throw exception;
        } finally {
            if (archive != null) {
                try {
                    Files.deleteIfExists(archive);
                } catch (IOException exception) {
                    log.warn("Unable to delete temporary CVM catalogue archive {}", archive, exception);
                }
            }
        }
    }

    private CvmArchiveResource findCatalogResource() {
        tools.jackson.databind.JsonNode metadata = client.get().uri(metadataUrl).retrieve()
                .body(tools.jackson.databind.JsonNode.class);
        if (metadata == null || !metadata.path("success").asBoolean()) {
            throw new IllegalStateException("CVM did not return valid fi-cad dataset metadata");
        }
        tools.jackson.databind.JsonNode resources = metadata.path("result").path("resources");
        if (!resources.isArray()) throw new IllegalStateException("CVM fi-cad dataset has no resources");
        for (tools.jackson.databind.JsonNode resource : resources) {
            String url = resource.path("url").asString("");
            String format = resource.path("format").asString("");
            if (url.isBlank() || !"ZIP".equalsIgnoreCase(format)) continue;
            java.net.URI uri = java.net.URI.create(url);
            if (!"https".equalsIgnoreCase(uri.getScheme())
                    || !"dados.cvm.gov.br".equalsIgnoreCase(uri.getHost())) {
                throw new IllegalStateException("Unexpected host in CVM catalogue resource URL");
            }
            String filename = uri.getPath().substring(uri.getPath().lastIndexOf('/') + 1)
                    .toLowerCase(Locale.ROOT);
            if (filename.equals("registro_fundo_classe.zip")
                    || filename.equals("registro_fundo_classe_.zip")) {
                String modified = resource.path("last_modified").asString("");
                return new CvmArchiveResource(url,
                        modified.isBlank() ? Instant.now() : parseTimestamp(modified));
            }
        }
        throw new IllegalStateException("CVM fi-cad ZIP resource containing registro_fundo.csv was not found");
    }

    private long importFunds(Path archive, CvmArchiveResource resource, UUID runId, long total,
            ImportProgress progress) {
        String sql = """
                INSERT INTO cvm_funds
                (id_registro_fundo, cnpj_fundo, codigo_cvm, denominacao_social, situacao,
                 data_registro, data_constituicao, data_cancelamento, data_inicio_situacao,
                 source_data, source_resource_url, source_updated_at, imported_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?::jsonb, ?, ?, CURRENT_TIMESTAMP)
                ON CONFLICT (id_registro_fundo) DO UPDATE SET
                  cnpj_fundo=EXCLUDED.cnpj_fundo, codigo_cvm=EXCLUDED.codigo_cvm,
                  denominacao_social=EXCLUDED.denominacao_social, situacao=EXCLUDED.situacao,
                  data_registro=EXCLUDED.data_registro, data_constituicao=EXCLUDED.data_constituicao,
                  data_cancelamento=EXCLUDED.data_cancelamento, data_inicio_situacao=EXCLUDED.data_inicio_situacao,
                  source_data=EXCLUDED.source_data, source_resource_url=EXCLUDED.source_resource_url,
                  source_updated_at=EXCLUDED.source_updated_at, imported_at=CURRENT_TIMESTAMP
                """;
        return importCsv(archive, "registro_fundo.csv", resource, runId, total, progress, sql, (ps, row, r) -> {
            ps.setString(1, required(row, "ID_Registro_Fundo"));
            ps.setString(2, cnpj(row.get("CNPJ_Fundo")));
            ps.setString(3, row.get("Codigo_CVM"));
            ps.setString(4, row.get("Denominacao_Social"));
            ps.setString(5, row.get("Situacao"));
            date(ps, 6, row.get("Data_Registro"));
            date(ps, 7, row.get("Data_Constituicao"));
            date(ps, 8, row.get("Data_Cancelamento"));
            date(ps, 9, row.get("Data_Inicio_Situacao"));
            ps.setString(10, json(row));
            ps.setString(11, r.url());
            ps.setTimestamp(12, java.sql.Timestamp.from(r.lastModified()));
        });
    }

    private long importClasses(Path archive, CvmArchiveResource resource, UUID runId, long total,
            ImportProgress progress) {
        String sql = """
                INSERT INTO cvm_fund_classes
                (id_registro_classe, id_registro_fundo, cnpj_classe, codigo_cvm, denominacao_social,
                 situacao, classificacao, classificacao_anbima, data_registro, data_constituicao,
                 data_inicio, data_inicio_situacao, patrimonio_liquido, data_patrimonio_liquido,
                 source_data, source_resource_url, source_updated_at, imported_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?::jsonb, ?, ?, CURRENT_TIMESTAMP)
                ON CONFLICT (id_registro_classe) DO UPDATE SET
                  id_registro_fundo=EXCLUDED.id_registro_fundo, cnpj_classe=EXCLUDED.cnpj_classe,
                  codigo_cvm=EXCLUDED.codigo_cvm, denominacao_social=EXCLUDED.denominacao_social,
                  situacao=EXCLUDED.situacao, classificacao=EXCLUDED.classificacao,
                  classificacao_anbima=EXCLUDED.classificacao_anbima, data_registro=EXCLUDED.data_registro,
                  data_constituicao=EXCLUDED.data_constituicao, data_inicio=EXCLUDED.data_inicio,
                  data_inicio_situacao=EXCLUDED.data_inicio_situacao,
                  patrimonio_liquido=EXCLUDED.patrimonio_liquido,
                  data_patrimonio_liquido=EXCLUDED.data_patrimonio_liquido,
                  source_data=EXCLUDED.source_data, source_resource_url=EXCLUDED.source_resource_url,
                  source_updated_at=EXCLUDED.source_updated_at, imported_at=CURRENT_TIMESTAMP
                """;
        return importCsv(archive, "registro_classe.csv", resource, runId, total, progress, sql, (ps, row, r) -> {
            ps.setString(1, required(row, "ID_Registro_Classe"));
            ps.setString(2, required(row, "ID_Registro_Fundo"));
            ps.setString(3, cnpj(row.get("CNPJ_Classe")));
            ps.setString(4, row.get("Codigo_CVM"));
            ps.setString(5, row.get("Denominacao_Social"));
            ps.setString(6, row.get("Situacao"));
            ps.setString(7, row.get("Classificacao"));
            ps.setString(8, row.get("Classificacao_Anbima"));
            date(ps, 9, row.get("Data_Registro"));
            date(ps, 10, row.get("Data_Constituicao"));
            date(ps, 11, row.get("Data_Inicio"));
            date(ps, 12, row.get("Data_Inicio_Situacao"));
            decimal(ps, 13, row.get("Patrimonio_Liquido"));
            date(ps, 14, row.get("Data_Patrimonio_Liquido"));
            ps.setString(15, json(row));
            ps.setString(16, r.url());
            ps.setTimestamp(17, java.sql.Timestamp.from(r.lastModified()));
        });
    }

    private long importSubclasses(Path archive, CvmArchiveResource resource, UUID runId, long total,
            ImportProgress progress) {
        String sql = """
                INSERT INTO cvm_fund_subclasses
                (id_subclasse, id_registro_classe, codigo_cvm, denominacao_social, situacao,
                 forma_condominio, exclusivo, publico_alvo, previdenciario, exclusivo_inr,
                 exclusivo_previdencia_complementar, data_constituicao, data_inicio,
                 data_inicio_situacao, source_data, source_resource_url, source_updated_at, imported_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?::jsonb, ?, ?, CURRENT_TIMESTAMP)
                ON CONFLICT (id_subclasse) DO UPDATE SET
                  id_registro_classe=EXCLUDED.id_registro_classe, codigo_cvm=EXCLUDED.codigo_cvm,
                  denominacao_social=EXCLUDED.denominacao_social, situacao=EXCLUDED.situacao,
                  forma_condominio=EXCLUDED.forma_condominio, exclusivo=EXCLUDED.exclusivo,
                  publico_alvo=EXCLUDED.publico_alvo, previdenciario=EXCLUDED.previdenciario,
                  exclusivo_inr=EXCLUDED.exclusivo_inr,
                  exclusivo_previdencia_complementar=EXCLUDED.exclusivo_previdencia_complementar,
                  data_constituicao=EXCLUDED.data_constituicao, data_inicio=EXCLUDED.data_inicio,
                  data_inicio_situacao=EXCLUDED.data_inicio_situacao, source_data=EXCLUDED.source_data,
                  source_resource_url=EXCLUDED.source_resource_url, source_updated_at=EXCLUDED.source_updated_at,
                  imported_at=CURRENT_TIMESTAMP
                """;
        return importCsv(archive, "registro_subclasse.csv", resource, runId, total, progress, sql,
                (ps, row, r) -> {
                    ps.setString(1, required(row, "ID_Subclasse"));
                    ps.setString(2, required(row, "ID_Registro_Classe"));
                    ps.setString(3, row.get("Codigo_CVM"));
                    ps.setString(4, row.get("Denominacao_Social"));
                    ps.setString(5, row.get("Situacao"));
                    ps.setString(6, row.get("Forma_Condominio"));
                    bool(ps, 7, row.get("Exclusivo"));
                    ps.setString(8, row.get("Publico_Alvo"));
                    bool(ps, 9, row.get("Previdenciario"));
                    bool(ps, 10, row.get("Exclusivo_INR"));
                    bool(ps, 11, row.get("Exclusivo_Previdencia_Complementar"));
                    date(ps, 12, row.get("Data_Constituicao"));
                    date(ps, 13, row.get("Data_Inicio"));
                    date(ps, 14, row.get("Data_Inicio_Situacao"));
                    ps.setString(15, json(row));
                    ps.setString(16, r.url());
                    ps.setTimestamp(17, java.sql.Timestamp.from(r.lastModified()));
                });
    }

    private long importCsv(Path archive, String filename, CvmArchiveResource resource, UUID runId, long total,
            ImportProgress progress, String sql, RowBinder binder) {
        List<Map<String, String>> batch = new ArrayList<>(BATCH_SIZE);
        long parsed = parser.forEachRecord(archive, filename, row -> {
            batch.add(row);
            if (batch.size() == BATCH_SIZE) {
                persistBatch(sql, batch, resource, binder, runId, total, progress);
            }
        });
        if (!batch.isEmpty()) persistBatch(sql, batch, resource, binder, runId, total, progress);
        return parsed;
    }

    private void persistBatch(String sql, List<Map<String, String>> rows, CvmArchiveResource resource,
            RowBinder binder, UUID runId, long total, ImportProgress progress) {
        List<Map<String, String>> chunk = List.copyOf(rows);
        jdbc.batchUpdate(sql, new BatchPreparedStatementSetter() {
            @Override
            public void setValues(java.sql.PreparedStatement ps, int i) throws java.sql.SQLException {
                try {
                    binder.bind(ps, chunk.get(i), resource);
                } catch (java.sql.SQLException exception) {
                    throw exception;
                } catch (Exception exception) {
                    throw new java.sql.SQLException("Invalid CVM catalogue row", exception);
                }
            }
            @Override public int getBatchSize() { return chunk.size(); }
        });
        progress.processed += chunk.size();
        importRuns.progress(runId, total, progress.processed, 0, 0, 0);
        rows.clear();
    }

    private String required(Map<String, String> row, String field) {
        String value = row.get(field);
        if (value == null || value.isBlank()) throw new IllegalArgumentException("CVM row missing " + field);
        return value.trim();
    }

    private String cnpj(String value) {
        if (value == null || value.isBlank()) return null;
        String normalized = value.replaceAll("\\D", "");
        if (normalized.length() != 14) return null;
        return normalized;
    }

    private void date(java.sql.PreparedStatement ps, int index, String value) throws java.sql.SQLException {
        if (value == null || value.isBlank()) { ps.setNull(index, java.sql.Types.DATE); return; }
        String v = value.trim();
        try {
            LocalDate date = v.contains("/") ? LocalDate.parse(v, DateTimeFormatter.ofPattern("dd/MM/uuuu"))
                    : LocalDate.parse(v);
            ps.setObject(index, date);
        } catch (DateTimeParseException exception) {
            ps.setNull(index, java.sql.Types.DATE);
        }
    }

    private void decimal(java.sql.PreparedStatement ps, int index, String value) throws java.sql.SQLException {
        if (value == null || value.isBlank()) { ps.setNull(index, java.sql.Types.NUMERIC); return; }
        try { ps.setBigDecimal(index, new BigDecimal(normalizeDecimal(value))); }
        catch (NumberFormatException exception) { ps.setNull(index, java.sql.Types.NUMERIC); }
    }

    private String normalizeDecimal(String value) {
        String normalized = value.trim();
        if (normalized.contains(",")) normalized = normalized.replace(".", "").replace(",", ".");
        return normalized;
    }

    private void bool(java.sql.PreparedStatement ps, int index, String value) throws java.sql.SQLException {
        if (value == null || value.isBlank()) { ps.setNull(index, java.sql.Types.BOOLEAN); return; }
        String v = value.trim().toUpperCase(Locale.ROOT);
        ps.setBoolean(index, List.of("S", "SIM", "TRUE", "1", "Y").contains(v));
    }

    private String json(Map<String, String> row) {
        StringBuilder out = new StringBuilder("{");
        boolean first = true;
        for (var entry : row.entrySet()) {
            if (!first) out.append(',');
            first = false;
            out.append('"').append(escape(entry.getKey())).append("\":");
            if (entry.getValue() == null) out.append("null");
            else out.append('"').append(escape(entry.getValue())).append('"');
        }
        return out.append('}').toString();
    }

    private String escape(String value) {
        StringBuilder escaped = new StringBuilder();
        for (int i = 0; i < value.length(); i++) {
            char ch = value.charAt(i);
            switch (ch) {
                case '"' -> escaped.append("\\\"");
                case '\\' -> escaped.append("\\\\");
                case '\n' -> escaped.append("\\n");
                case '\r' -> escaped.append("\\r");
                case '\t' -> escaped.append("\\t");
                default -> {
                    if (ch < 0x20) escaped.append(String.format("\\u%04x", (int) ch));
                    else escaped.append(ch);
                }
            }
        }
        return escaped.toString();
    }

    private Instant parseTimestamp(String value) {
        try { return Instant.parse(value); }
        catch (RuntimeException ignored) {
            return java.time.LocalDateTime.parse(value, DateTimeFormatter.ISO_LOCAL_DATE_TIME)
                    .toInstant(java.time.ZoneOffset.UTC);
        }
    }

    @FunctionalInterface
    private interface RowBinder {
        void bind(java.sql.PreparedStatement ps, Map<String, String> row, CvmArchiveResource resource)
                throws Exception;
    }

    private static final class ImportProgress {
        private long processed;
    }

    private record CvmArchiveResource(String url, Instant lastModified) {}
    public record CatalogImportResult(UUID runId, int funds, int classes, int subclasses) {}
}
