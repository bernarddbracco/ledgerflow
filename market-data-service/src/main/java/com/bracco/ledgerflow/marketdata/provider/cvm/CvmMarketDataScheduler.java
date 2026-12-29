package com.bracco.ledgerflow.marketdata.provider.cvm;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnExpression("${app.imports.scheduling-enabled:true} && ${app.market-data.cvm.enabled:true}")
public class CvmMarketDataScheduler {
    private static final Logger log = LoggerFactory.getLogger(CvmMarketDataScheduler.class);
    private final CvmMarketDataAdapter adapter;

    public CvmMarketDataScheduler(CvmMarketDataAdapter adapter) {
        this.adapter = adapter;
    }

    @Scheduled(cron = "${app.market-data.cvm.cron:0 15 9 * * MON-SAT}", zone = "America/Sao_Paulo")
    public void synchronizeDailyNav() {
        try {
            adapter.importLatest("scheduled");
        } catch (RuntimeException exception) {
            log.error("CVM daily NAV import failed; other providers remain independent", exception);
        }
    }
}
