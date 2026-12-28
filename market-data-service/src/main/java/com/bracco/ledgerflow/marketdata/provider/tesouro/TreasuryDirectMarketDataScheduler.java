package com.bracco.ledgerflow.marketdata.provider.tesouro;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnExpression("${app.imports.scheduling-enabled:false} && ${app.market-data.treasury-direct.enabled:false}")
public class TreasuryDirectMarketDataScheduler {

    private static final Logger log = LoggerFactory.getLogger(TreasuryDirectMarketDataScheduler.class);
    private final TreasuryDirectMarketDataAdapter adapter;

    public TreasuryDirectMarketDataScheduler(TreasuryDirectMarketDataAdapter adapter) {
        this.adapter = adapter;
    }

    @Scheduled(
            cron = "${app.market-data.treasury-direct.cron:0 0 9 * * MON-FRI}",
            zone = "America/Sao_Paulo")
    public void synchronizeLatestQuotes() {
        try {
            adapter.importLatest("scheduled");
        } catch (RuntimeException exception) {
            log.error("Tesouro Direto scheduled import failed; existing observations were preserved", exception);
        }
    }
}
