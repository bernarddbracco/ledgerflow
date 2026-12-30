package com.bracco.ledgerflow.smartimport;

import com.bracco.ledgerflow.portfolio.Portfolio;
import com.bracco.ledgerflow.user.User;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class SmartImportJobService {

    private final SmartImportJobRepository repository;

    public SmartImportJobService(SmartImportJobRepository repository) {
        this.repository = repository;
    }

    @Transactional
    public Map<String, Object> persistAnalysis(
            User owner,
            Portfolio portfolio,
            String originalFilename,
            byte[] sourceFile,
            Map<String, Object> extraction) {
        String sourceHash = sha256(sourceFile);
        String reportedHash = Objects.toString(extraction.get("source_file_sha256"), "");
        if (!MessageDigest.isEqual(sourceHash.getBytes(java.nio.charset.StandardCharsets.US_ASCII),
                reportedHash.getBytes(java.nio.charset.StandardCharsets.US_ASCII))) {
            throw new IllegalArgumentException("Smart Import source-file checksum does not match the uploaded document.");
        }

        UUID extractionId;
        try {
            extractionId = UUID.fromString(Objects.toString(extraction.get("extraction_id"), ""));
        } catch (IllegalArgumentException exception) {
            throw new IllegalArgumentException("Smart Import returned an invalid extraction identifier.", exception);
        }

        String model = Objects.toString(extraction.get("model"), "").trim();
        String documentType = Objects.toString(extraction.get("document_type"), "UNKNOWN").trim();
        if (model.isBlank() || documentType.isBlank()) {
            throw new IllegalArgumentException("Smart Import returned incomplete extraction metadata.");
        }

        int positions = listSize(extraction.get("positions"));
        int transactions = listSize(extraction.get("transactions"));
        int cashMovements = listSize(extraction.get("cash_movements"));
        Map<String, Object> payload = new LinkedHashMap<>(extraction);

        SmartImportJob job = repository.save(new SmartImportJob(
                owner, portfolio, safeFilename(originalFilename), sourceHash, extractionId,
                model, documentType, positions, transactions, cashMovements, payload));

        payload.put("job_id", job.getId().toString());
        payload.put("job_status", job.getStatus().name());
        payload.put("job_created_at", job.getCreatedAt().toString());
        return payload;
    }

    @Transactional(readOnly = true)
    public List<SmartImportJobSummary> findRecent(UUID ownerId, UUID portfolioId) {
        return repository.findTop25ByOwner_IdAndPortfolio_IdOrderByCreatedAtDesc(ownerId, portfolioId)
                .stream().map(SmartImportJobSummary::from).toList();
    }

    @Transactional(readOnly = true)
    public Map<String, Object> findOwnedExtraction(UUID jobId, UUID ownerId) {
        SmartImportJob job = repository.findByIdAndOwner_Id(jobId, ownerId)
                .orElseThrow(() -> new SmartImportJobNotFoundException(jobId));
        Map<String, Object> payload = new LinkedHashMap<>(job.getExtractionPayload());
        payload.put("job_id", job.getId().toString());
        payload.put("job_status", job.getStatus().name());
        payload.put("job_created_at", job.getCreatedAt().toString());
        return payload;
    }

    private static int listSize(Object value) {
        return value instanceof List<?> items ? items.size() : 0;
    }

    private static String sha256(byte[] sourceFile) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(sourceFile));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is not available on this runtime.", exception);
        }
    }

    private static String safeFilename(String filename) {
        String safe = filename == null ? "document" : filename.replace("\\", "/");
        safe = safe.substring(safe.lastIndexOf("/") + 1).replaceAll("[\\r\\n\\\"]", "_").trim();
        if (safe.isBlank()) return "document";
        return safe.length() > 255 ? safe.substring(safe.length() - 255) : safe;
    }

    public record SmartImportJobSummary(
            UUID id,
            String originalFilename,
            String documentType,
            SmartImportJobStatus status,
            int positionCount,
            int transactionCount,
            int cashMovementCount,
            java.time.Instant createdAt) {
        static SmartImportJobSummary from(SmartImportJob job) {
            return new SmartImportJobSummary(job.getId(), job.getOriginalFilename(),
                    job.getDocumentType(), job.getStatus(), job.getPositionCount(),
                    job.getTransactionCount(), job.getCashMovementCount(), job.getCreatedAt());
        }
    }
}
