package com.bracco.ledgerflow.marketdata.provider.b3;

import java.time.LocalDate;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnExpression("${app.imports.scheduling-enabled:false} && ${app.market-data.b3-cotahist.enabled:false}")
public class B3CotahistScheduler {

    private static final Logger log = LoggerFactory.getLogger(B3CotahistScheduler.class);
    private final B3CotahistMarketDataAdapter adapter;

    public B3CotahistScheduler(B3CotahistMarketDataAdapter adapter) {
        this.adapter = adapter;
    }

    @Scheduled(cron = "${app.market-data.b3-cotahist.cron:0 30 19 * * MON-FRI}", zone = "America/Sao_Paulo")
    public void synchronizeLatestQuotes() {
        try {
            adapter.importDaily(LocalDate.now(), "scheduled");
        } catch (RuntimeException exception) {
            log.error("B3 COTAHIST scheduled import failed; existing observations were preserved", exception);
        }
    }
}
