package com.bracco.ledgerflow.marketdata.cvm;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "app.market-data.cvm.catalog-enabled", havingValue = "true")
public class CvmFundCatalogScheduler {

    private static final Logger log = LoggerFactory.getLogger(CvmFundCatalogScheduler.class);
    private final CvmFundCatalogService catalog;

    public CvmFundCatalogScheduler(CvmFundCatalogService catalog) {
        this.catalog = catalog;
    }

    @Scheduled(cron = "${app.market-data.cvm.catalog-cron:0 30 8 * * TUE-SAT}", zone = "America/Sao_Paulo")
    public void syncCatalog() {
        try {
            var result = catalog.sync();
            log.info("CVM catalog sync: created={}, existing={}, skipped={}",
                    result.created(), result.existing(), result.skipped());
        } catch (RuntimeException exception) {
            log.error("CVM catalog synchronization failed", exception);
        }
    }
}
