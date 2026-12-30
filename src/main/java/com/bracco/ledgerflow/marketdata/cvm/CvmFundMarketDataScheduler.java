package com.bracco.ledgerflow.marketdata.cvm;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(
        prefix = "app.market-data.cvm",
        name = "enabled",
        havingValue = "true"
)
public class CvmFundMarketDataScheduler {

    private static final Logger log = LoggerFactory.getLogger(CvmFundMarketDataScheduler.class);
    private final CvmFundMarketDataService marketDataService;

    public CvmFundMarketDataScheduler(CvmFundMarketDataService marketDataService) {
        this.marketDataService = marketDataService;
    }

    @Scheduled(
            cron = "${app.market-data.cvm.cron:0 15 9 * * MON-SAT}",
            zone = "America/Sao_Paulo"
    )
    public void synchronizeFundNav() {
        try {
            marketDataService.syncRecentMonths();
        } catch (Exception exception) {
            log.error("CVM fund NAV synchronization failed; existing price history was preserved", exception);
        }
    }
}
