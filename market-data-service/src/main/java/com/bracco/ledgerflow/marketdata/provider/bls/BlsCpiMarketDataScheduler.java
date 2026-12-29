package com.bracco.ledgerflow.marketdata.provider.bls;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnExpression("${app.imports.scheduling-enabled:true} && ${app.market-data.bls-cpi.enabled:true}")
public class BlsCpiMarketDataScheduler {
    private static final Logger log = LoggerFactory.getLogger(BlsCpiMarketDataScheduler.class);
    private final BlsCpiMarketDataAdapter adapter;

    public BlsCpiMarketDataScheduler(BlsCpiMarketDataAdapter adapter) {
        this.adapter = adapter;
    }

    @Scheduled(cron = "${app.market-data.bls-cpi.cron:0 0 13 * * MON-FRI}", zone = "America/New_York")
    public void synchronizeCpi() {
        try {
            adapter.importLatestTenYears("scheduled");
        } catch (RuntimeException exception) {
            log.error("BLS CPI import failed; other market-data providers remain independent", exception);
        }
    }
}
