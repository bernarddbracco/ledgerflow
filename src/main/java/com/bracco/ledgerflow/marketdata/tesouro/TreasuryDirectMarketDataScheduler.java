package com.bracco.ledgerflow.marketdata.tesouro;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(
        prefix = "app.market-data.treasury-direct",
        name = "enabled",
        havingValue = "true"
)
public class TreasuryDirectMarketDataScheduler {

    private static final Logger log = LoggerFactory.getLogger(TreasuryDirectMarketDataScheduler.class);
    private final TreasuryDirectMarketDataService marketDataService;

    public TreasuryDirectMarketDataScheduler(TreasuryDirectMarketDataService marketDataService) {
        this.marketDataService = marketDataService;
    }

    @Scheduled(
            cron = "${app.market-data.treasury-direct.cron:0 0 9 * * MON-FRI}",
            zone = "America/Sao_Paulo"
    )
    public void synchronizeDailyPrices() {
        try {
            marketDataService.syncLatest();
        } catch (Exception exception) {
            log.error("Tesouro Direto market-data synchronization failed; existing prices were preserved", exception);
        }
    }
}
