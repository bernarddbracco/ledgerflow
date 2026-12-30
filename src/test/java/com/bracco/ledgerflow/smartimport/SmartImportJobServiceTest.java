package com.bracco.ledgerflow.smartimport;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class SmartImportJobServiceTest {

    @Mock
    private SmartImportJobRepository repository;

    @InjectMocks
    private SmartImportJobService service;

    @Test
    void rejectsExtractionWhenSourceChecksumDoesNotMatchUploadedFile() {
        byte[] source = "synthetic statement".getBytes(StandardCharsets.UTF_8);
        Map<String, Object> extraction = Map.of("source_file_sha256", "incorrect");

        assertThatThrownBy(() -> service.persistAnalysis(null, null, "statement.pdf", source, extraction))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("checksum");

        verify(repository, never()).save(any());
    }

    @Test
    void persistsDraftWithVerifiedChecksumAndCandidateCounts() throws Exception {
        byte[] source = "synthetic statement".getBytes(StandardCharsets.UTF_8);
        String hash = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(source));
        Map<String, Object> extraction = Map.of(
                "source_file_sha256", hash,
                "extraction_id", "d9b2f4b8-9f08-4c1e-a2b4-9f2f43e3b4c1",
                "model", "gemini-test",
                "document_type", "BROKERAGE_STATEMENT",
                "positions", List.of(Map.of("ticker", "TEST11")),
                "transactions", List.of(),
                "cash_movements", List.of(Map.of("amount", "100.00")));

        when(repository.save(any(SmartImportJob.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        Map<String, Object> result = service.persistAnalysis(
                null, null, "C:\\uploads\\statement.pdf", source, extraction);

        assertThat(result.get("job_id")).isNotNull();
        assertThat(result.get("job_status")).isEqualTo("ANALYZED");
        assertThat(result.get("source_file_sha256")).isEqualTo(hash);
        verify(repository).save(any(SmartImportJob.class));
    }
}
