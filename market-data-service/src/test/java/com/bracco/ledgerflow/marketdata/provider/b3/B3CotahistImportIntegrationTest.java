package com.bracco.ledgerflow.marketdata.provider.b3;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

@Testcontainers
@SpringBootTest(properties = {
        "app.kafka.enabled=false",
        "app.imports.scheduling-enabled=false",
        "spring.kafka.listener.auto-startup=false"
})
class B3CotahistImportIntegrationTest {

    @Container
    @ServiceConnection
    static final PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17-alpine");

    @Autowired
    private B3CotahistMarketDataAdapter adapter;

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void importsAuthorizedCotahistZipIdempotentlyIntoMarketData() throws Exception {
        byte[] archive = zip(record());
        var firstRunId = adapter.startImport("COTAHIST_A2026.ZIP", "integration-test");
        assertThat(jdbc.queryForObject(
                "select status from market_data_import_runs where id = ?",
                String.class, firstRunId)).isEqualTo("RUNNING");

        var first = adapter.importFile(
                new ByteArrayInputStream(archive), "COTAHIST_A2026.ZIP", firstRunId);
        var second = adapter.importFile(new ByteArrayInputStream(archive), "COTAHIST_A2026.ZIP", "integration-test");

        assertThat(first.recordsReceived()).isEqualTo(1);
        assertThat(first.recordsInserted()).isEqualTo(1);
        assertThat(second.recordsReceived()).isEqualTo(1);
        assertThat(second.recordsSkipped()).isEqualTo(1);
        assertThat(jdbc.queryForObject(
                "select count(*) from market_prices where provider_code = 'B3_COTAHIST'",
                Long.class)).isEqualTo(1L);
        assertThat(jdbc.queryForObject(
                "select count(*) from market_data_import_runs where provider_code = 'B3_COTAHIST'",
                Long.class)).isEqualTo(2L);
    }

    private byte[] zip(String contents) throws Exception {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(bytes)) {
            zip.putNextEntry(new ZipEntry("COTAHIST.TXT"));
            zip.write(contents.getBytes(StandardCharsets.ISO_8859_1));
            zip.closeEntry();
        }
        return bytes.toByteArray();
    }

    private String record() {
        char[] chars = " ".repeat(245).toCharArray();
        put(chars, 0, 2, "01");
        put(chars, 2, 10, "20261223");
        put(chars, 10, 12, "02");
        put(chars, 12, 24, "PETR4");
        put(chars, 24, 27, "010");
        put(chars, 27, 39, "PETROBRAS");
        put(chars, 39, 49, "ON");
        put(chars, 52, 56, "R$");
        put(chars, 108, 121, "0000000003542");
        put(chars, 210, 217, "0000001");
        put(chars, 230, 242, "BRPETRACNPR6");
        return "00header\n" + new String(chars) + "\n99trailer";
    }

    private void put(char[] target, int start, int end, String value) {
        String padded = start == 108 || start == 210
                ? String.format("%" + (end - start) + "s", value)
                : String.format("%-" + (end - start) + "s", value);
        for (int i = start; i < end; i++) target[i] = padded.charAt(i - start);
    }
}
