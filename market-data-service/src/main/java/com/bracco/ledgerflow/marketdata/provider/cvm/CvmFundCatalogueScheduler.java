package com.bracco.ledgerflow.marketdata.provider.cvm;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Keeps the complete CVM catalogue and the latest daily-history window synchronized. */
@Component
@ConditionalOnExpression("${app.imports.scheduling-enabled:true} && ${app.market-data.cvm.enabled:true}")
public class CvmFundCatalogueScheduler {

    private static final Logger log = LoggerFactory.getLogger(CvmFundCatalogueScheduler.class);

    private final CvmFundCatalogImportService catalogue;
    private final CvmFundDailyHistoryImportService history;
    private final CvmFundDocumentCatalogImportService documents;

    public CvmFundCatalogueScheduler(CvmFundCatalogImportService catalogue,
            CvmFundDailyHistoryImportService history, CvmFundDocumentCatalogImportService documents) {
        this.catalogue = catalogue;
        this.history = history;
        this.documents = documents;
    }

    @Scheduled(cron = "${app.market-data.cvm.catalog-cron:0 30 9 * * TUE-SAT}", zone = "America/Sao_Paulo")
    public void synchronizeCatalogue() {
        try {
            catalogue.importComplete("scheduled");
        } catch (RuntimeException exception) {
            log.error("CVM fund catalogue refresh failed; other providers remain independent", exception);
        }
    }

    @Scheduled(cron = "${app.market-data.cvm.history-cron:0 45 9 * * TUE-SAT}", zone = "America/Sao_Paulo")
    public void synchronizeRecentDailyHistory() {
        try {
            history.importRecentHistory("scheduled");
        } catch (RuntimeException exception) {
            log.error("CVM recent daily history refresh failed; other providers remain independent", exception);
        }
    }

    @Scheduled(cron = "${app.market-data.cvm.documents-cron:0 0 10 * * TUE-SAT}", zone = "America/Sao_Paulo")
    public void synchronizeDocumentResourceCatalogue() {
        try {
            documents.importResourceCatalog("scheduled");
        } catch (RuntimeException exception) {
            log.error("CVM document resource catalogue refresh failed; other providers remain independent", exception);
        }
    }
}
