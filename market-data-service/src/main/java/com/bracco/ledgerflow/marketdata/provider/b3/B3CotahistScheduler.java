package com.bracco.ledgerflow.marketdata.provider.b3;

import java.nio.file.Files;
import java.nio.file.Path;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@org.springframework.boot.autoconfigure.condition.ConditionalOnExpression("\${app.imports.scheduling-enabled:false} && \${app.market-data.b3-cotahist.file-enabled:false}")
public class B3CotahistScheduler {

    private static final Logger log = LoggerFactory.getLogger(B3CotahistScheduler.class);
    private final B3CotahistMarketDataAdapter adapter;
    private final Path file;

    public B3CotahistScheduler(B3CotahistMarketDataAdapter adapter,
            @Value("${app.market-data.b3-cotahist.file-path}") String filePath) {
        this.adapter = adapter;
        this.file = Path.of(filePath);
    }

    @Scheduled(cron = "${app.market-data.b3-cotahist.cron:0 30 19 * * MON-FRI}", zone = "America/Sao_Paulo")
    public void importAuthorizedFile() {
        try (var input = Files.newInputStream(file)) {
            var result = adapter.importFile(input, file.getFileName().toString(), "scheduled-authorized-file");
            log.info("B3 COTAHIST local-file import: received={}, inserted={}, updated={}, skipped={}, failed={}",
                    result.recordsReceived(), result.recordsInserted(), result.recordsUpdated(),
                    result.recordsSkipped(), result.recordsFailed());
        } catch (Exception exception) {
            log.error("B3 COTAHIST authorized local-file import failed", exception);
        }
    }
}
