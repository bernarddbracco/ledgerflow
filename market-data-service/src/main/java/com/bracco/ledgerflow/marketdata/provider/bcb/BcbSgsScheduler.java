package com.bracco.ledgerflow.marketdata.provider.bcb;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnExpression("${app.imports.scheduling-enabled:true} && ${app.market-data.bcb-sgs.enabled:true}")
public class BcbSgsScheduler {
    private static final Logger log = LoggerFactory.getLogger(BcbSgsScheduler.class);
    private final BcbSgsODataAdapter adapter;

    public BcbSgsScheduler(BcbSgsODataAdapter adapter) {
        this.adapter = adapter;
    }

    @Scheduled(cron = "${app.market-data.bcb-sgs.cron:0 30 9 * * MON-FRI}", zone = "America/Sao_Paulo")
    public void synchronizeEconomicSeries() {
        try {
            adapter.importRecent(90, "scheduled");
        } catch (RuntimeException exception) {
            log.error("BCB SGS OData import failed; other providers remain independent", exception);
        }
    }
}
