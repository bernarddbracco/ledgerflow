package com.bracco.ledgerflow.marketdata.provider.cvm;

import com.bracco.ledgerflow.marketdata.domain.MarketDataImportRunService;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.net.URI;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.JsonNode;

/** Downloads CVM Lâmina archives, extracts text with PDFBox and records deterministic rules. */
@Service
public class CvmFundDocumentExtractionService {

    private static final Logger log = LoggerFactory.getLogger(CvmFundDocumentExtractionService.class);
    private static final String DEFAULT_METADATA_URL =
            "https://dados.cvm.gov.br/api/3/action/package_show?id=fi-doc-lamina";
    private static final Pattern CNPJ_IN_FILENAME = Pattern.compile("(?<!\\d)(\\d{14})(?!\\d)");
    private static final Pattern LABELED_CNPJ = Pattern.compile(
            "(?i)CNPJ(?:\\s+do\\s+fundo)?\\s*[:\\-]?\\s*([0-9./-]{14,18})");
    private static final Pattern MONTH_IN_FILENAME = Pattern.compile("(\\d{6})\\.zip$", Pattern.CASE_INSENSITIVE);

    private final RestClient client;
    private final JdbcTemplate jdbc;
    private final MarketDataImportRunService importRuns;
    private final CvmFundRuleTextExtractor ruleExtractor;
    private final String metadataUrl;

    public CvmFundDocumentExtractionService(JdbcTemplate jdbc, MarketDataImportRunService importRuns,
            CvmFundRuleTextExtractor ruleExtractor,
            @Value("${app.market-data.cvm.lamina-metadata-url:" + DEFAULT_METADATA_URL + "}") String metadataUrl) {
        var factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(15));
        factory.setReadTimeout(Duration.ofSeconds(240));
        this.client = RestClient.builder().requestFactory(factory).build();
        this.jdbc = jdbc;
        this.importRuns = importRuns;
        this.ruleExtractor = ruleExtractor;
        this.metadataUrl = metadataUrl;
    }

    public ExtractionResult extractAllAvailableLaminae(String requestedBy) {
        UUID runId = importRuns.start("CVM", "FUND_LAMINA_EXTRACTION",
                Map.of("dataset", "fi-doc-lamina", "scope", "all_zip_resources",
                        "extractor", "Apache PDFBox + deterministic Java rules"), requestedBy);
        long pdfs = 0;
        long extracted = 0;
        long rules = 0;
        long failed = 0;
        try {
            List<ArchiveResource> archives = archiveResources();
            if (archives.isEmpty()) throw new IllegalStateException("CVM did not publish any Lâmina ZIP archives");
            for (ArchiveResource archive : archives) {
                byte[] bytes = client.get().uri(archive.url()).retrieve().body(byte[].class);
                if (bytes == null || bytes.length == 0) {
                    failed++;
                    continue;
                }
                try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(bytes))) {
                    ZipEntry entry;
                    while ((entry = zip.getNextEntry()) != null) {
                        if (entry.isDirectory() || !entry.getName().toLowerCase().endsWith(".pdf")) continue;
                        pdfs++;
                        try {
                            byte[] pdf = zip.readAllBytes();
                            DocumentExtractionResult result = extractPdf(archive, entry.getName(), pdf);
                            if (result.extracted()) extracted++;
                            rules += result.rules();
                        } catch (RuntimeException exception) {
                            failed++;
                            log.warn("Unable to extract CVM Lâmina PDF {} from {}", entry.getName(), archive.url(), exception);
                        }
                        if (pdfs % 25 == 0) {
                            importRuns.progress(runId, pdfs, extracted, rules, 0, failed);
                        }
                    }
                } catch (IOException exception) {
                    failed++;
                    log.error("Unable to read CVM Lâmina ZIP {}", archive.url(), exception);
                }
                importRuns.progress(runId, pdfs, extracted, rules, 0, failed);
            }
            jdbc.execute("SELECT refresh_cvm_fund_operational_rules()");
            importRuns.complete(runId, pdfs, extracted, rules, 0, failed);
            return new ExtractionResult(runId, archives.size(), pdfs, extracted, rules, failed);
        } catch (RuntimeException exception) {
            importRuns.fail(runId, exception.getMessage());
            throw exception;
        }
    }

    private List<ArchiveResource> archiveResources() {
        JsonNode metadata = client.get().uri(metadataUrl).retrieve().body(JsonNode.class);
        if (metadata == null || !metadata.path("success").asBoolean()) {
            throw new IllegalStateException("CVM did not return valid Lâmina dataset metadata");
        }
        JsonNode resources = metadata.path("result").path("resources");
        if (!resources.isArray()) throw new IllegalStateException("CVM Lâmina dataset has no resource list");
        List<ArchiveResource> result = new ArrayList<>();
        for (JsonNode resource : resources) {
            if (!"ZIP".equalsIgnoreCase(resource.path("format").asString(""))) continue;
            String url = resource.path("url").asString("");
            if (url.isBlank()) continue;
            URI uri = URI.create(url);
            if (!"https".equalsIgnoreCase(uri.getScheme()) || !"dados.cvm.gov.br".equalsIgnoreCase(uri.getHost())) {
                throw new IllegalStateException("Unexpected host in CVM Lâmina resource URL");
            }
            String filename = uri.getPath().substring(uri.getPath().lastIndexOf('/') + 1);
            if (filename.toLowerCase().contains("dicionario") || filename.toLowerCase().contains("dictionary")) continue;
            Matcher monthMatcher = MONTH_IN_FILENAME.matcher(filename);
            LocalDate referenceDate = monthMatcher.find()
                    ? YearMonth.parse(monthMatcher.group(1), DateTimeFormatter.ofPattern("uuuuMM")).atDay(1)
                    : null;
            String modified = resource.path("last_modified").asString("");
            Instant lastModified = modified.isBlank() ? Instant.now() : parseTimestamp(modified);
            result.add(new ArchiveResource(url, filename, referenceDate, lastModified));
        }
        return List.copyOf(result);
    }

    private DocumentExtractionResult extractPdf(ArchiveResource archive, String entryName, byte[] pdfBytes) {
        if (pdfBytes.length == 0) return new DocumentExtractionResult(false, 0);
        String text;
        Map<String, PageRule> foundRules = new LinkedHashMap<>();
        try (PDDocument document = Loader.loadPDF(pdfBytes)) {
            PDFTextStripper stripper = new PDFTextStripper();
            text = stripper.getText(document);
            for (int page = 1; page <= document.getNumberOfPages(); page++) {
                stripper.setStartPage(page);
                stripper.setEndPage(page);
                String pageText = stripper.getText(document);
                for (var rule : ruleExtractor.extract(pageText)) {
                    foundRules.putIfAbsent(rule.ruleCode(), new PageRule(page, rule));
                }
            }
        } catch (IOException exception) {
            throw new IllegalArgumentException("Invalid CVM PDF", exception);
        }
        String cnpj = extractCnpj(entryName, text);
        String sourceUrl = archive.url() + "#entry=" + entryName.replace(" ", "%20");
        UUID documentId = upsertDocument(archive, entryName, sourceUrl, cnpj, pdfBytes, text);
        int storedRules = 0;
        if (cnpj != null) {
            for (PageRule pageRule : foundRules.values()) {
                upsertRule(documentId, cnpj, pageRule);
                storedRules++;
            }
        }
        return new DocumentExtractionResult(text != null && !text.isBlank(), storedRules);
    }

    private UUID upsertDocument(ArchiveResource archive, String entryName, String sourceUrl,
            String cnpj, byte[] pdfBytes, String text) {
        String entityType = cnpj == null ? "UNKNOWN" : "FUND";
        String entityId = cnpj;
        String extractionStatus = text == null || text.isBlank() ? "PARTIAL" : "EXTRACTED";
        String metadata = "{\"archiveUrl\":\"" + escape(archive.url())
                + "\",\"entryName\":\"" + escape(entryName)
                + "\",\"archiveFilename\":\"" + escape(archive.filename()) + "\"}";
        String sql = """
                INSERT INTO cvm_fund_documents
                (id, dataset_id, cvm_entity_type, cvm_entity_id, cnpj, document_type,
                 document_title, reference_date, publication_date, original_url, storage_uri,
                 content_type, content_sha256, extracted_text, extraction_status, source_metadata, imported_at)
                VALUES (?, 'fi-doc-lamina', ?, ?, ?, 'LAMINA', ?, ?, ?, ?, NULL, 'application/pdf',
                        ?, ?, ?, ?::jsonb, CURRENT_TIMESTAMP)
                ON CONFLICT (dataset_id, original_url) DO UPDATE SET
                  cvm_entity_type=EXCLUDED.cvm_entity_type, cvm_entity_id=EXCLUDED.cvm_entity_id,
                  cnpj=EXCLUDED.cnpj, document_title=EXCLUDED.document_title,
                  reference_date=EXCLUDED.reference_date, publication_date=EXCLUDED.publication_date,
                  storage_uri=EXCLUDED.storage_uri, content_type=EXCLUDED.content_type,
                  content_sha256=EXCLUDED.content_sha256, extracted_text=EXCLUDED.extracted_text,
                  extraction_status=EXCLUDED.extraction_status, source_metadata=EXCLUDED.source_metadata,
                  imported_at=CURRENT_TIMESTAMP
                RETURNING id
                """;
        return jdbc.queryForObject(sql, UUID.class, UUID.randomUUID(), entityType, entityId, cnpj,
                entryName.length() > 500 ? entryName.substring(0, 500) : entryName,
                archive.referenceDate(), LocalDate.ofInstant(archive.lastModified(), ZoneOffset.UTC),
                sourceUrl, sha256(pdfBytes), text, extractionStatus, metadata);
    }

    private void upsertRule(UUID documentId, String cnpj, PageRule pageRule) {
        var rule = pageRule.rule();
        jdbc.update("""
                INSERT INTO cvm_fund_rules
                (id, cvm_entity_type, cvm_entity_id, cnpj, rule_code, value_numeric, value_text, unit,
                 source_document_id, source_page, evidence_text, extraction_method, confidence,
                 review_status, extracted_at)
                VALUES (?, 'FUND', ?, ?, ?, ?, ?, ?, ?, ?, ?, 'PDF_TEXT', ?, 'PENDING_REVIEW', CURRENT_TIMESTAMP)
                ON CONFLICT (source_document_id, rule_code) WHERE source_document_id IS NOT NULL
                DO UPDATE SET value_numeric=EXCLUDED.value_numeric, value_text=EXCLUDED.value_text,
                  unit=EXCLUDED.unit, source_page=EXCLUDED.source_page, evidence_text=EXCLUDED.evidence_text,
                  confidence=EXCLUDED.confidence, extracted_at=CURRENT_TIMESTAMP
                """, UUID.randomUUID(), cnpj, cnpj, rule.ruleCode(), rule.valueNumeric(), rule.valueText(), rule.unit(),
                documentId, pageRule.page(), rule.evidenceText(), rule.confidence());
    }

    private String extractCnpj(String filename, String text) {
        Matcher filenameMatcher = CNPJ_IN_FILENAME.matcher(filename);
        if (filenameMatcher.find()) return filenameMatcher.group(1);
        if (text == null) return null;
        Matcher labeled = LABELED_CNPJ.matcher(text);
        if (labeled.find()) {
            String digits = labeled.group(1).replaceAll("\\D", "");
            if (digits.length() == 14) return digits;
        }
        return null;
    }

    private String sha256(byte[] bytes) {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes)); }
        catch (Exception exception) { throw new IllegalStateException("Unable to hash CVM PDF", exception); }
    }

    private String escape(String value) {
        return value.replace("\\", "\\\\").replace("\"", "\\\"")
                .replace("\n", "\\n").replace("\r", "\\r");
    }

    private Instant parseTimestamp(String value) {
        try { return Instant.parse(value); }
        catch (RuntimeException ignored) {
            return java.time.LocalDateTime.parse(value, DateTimeFormatter.ISO_LOCAL_DATE_TIME)
                    .toInstant(ZoneOffset.UTC);
        }
    }

    private record ArchiveResource(String url, String filename, LocalDate referenceDate, Instant lastModified) {}
    private record PageRule(int page, CvmFundRuleTextExtractor.ExtractedFundRule rule) {}
    private record DocumentExtractionResult(boolean extracted, int rules) {}
    public record ExtractionResult(UUID runId, int archivesProcessed, long pdfsProcessed,
            long pdfsWithText, long rulesExtracted, long failures) {}
}
