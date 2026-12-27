package com.bracco.ledgerflow.marketdata.b3;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "app.market-data.b3.file-enabled", havingValue = "true")
public class B3CotahistScheduler {

    private static final Logger log = LoggerFactory.getLogger(B3CotahistScheduler.class);
    private final B3CotahistImportService importer;
    private final Path file;

    public B3CotahistScheduler(B3CotahistImportService importer,
            @Value("${app.market-data.b3.file-path}") String filePath) {
        this.importer = importer;
        this.file = Path.of(filePath);
    }

    @Scheduled(cron = "${app.market-data.b3.cron:0 30 19 * * MON-FRI}", zone = "America/Sao_Paulo")
    public void importAuthorizedFile() {
        try (var reader = Files.newBufferedReader(file, StandardCharsets.ISO_8859_1)) {
            var result = importer.importFile(reader);
            log.info("B3 COTAHIST import: imported={}, skipped={}, duplicates={}",
                    result.imported(), result.skipped(), result.duplicates());
        } catch (IOException | RuntimeException exception) {
            log.error("B3 COTAHIST file import failed", exception);
        }
    }
}
