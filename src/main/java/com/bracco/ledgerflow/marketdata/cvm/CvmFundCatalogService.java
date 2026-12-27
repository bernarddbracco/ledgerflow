package com.bracco.ledgerflow.marketdata.cvm;

import com.bracco.ledgerflow.instrument.AssetClass;
import com.bracco.ledgerflow.instrument.InstrumentAlreadyExistsException;
import com.bracco.ledgerflow.instrument.InstrumentService;
import com.bracco.ledgerflow.instrument.InvestmentInstrumentRepository;
import java.time.Duration;
import java.util.Locale;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

@Service
public class CvmFundCatalogService {

    private final CvmFundCatalogParser parser;
    private final InstrumentService instruments;
    private final InvestmentInstrumentRepository repository;
    private final RestClient client;
    private final String catalogUrl;

    public CvmFundCatalogService(CvmFundCatalogParser parser, InstrumentService instruments,
            InvestmentInstrumentRepository repository,
            @Value("${app.market-data.cvm.catalog-url:https://dados.cvm.gov.br/dados/FI/CAD/DADOS/registro_fundo_classe.zip}")
            String catalogUrl) {
        this.parser = parser;
        this.instruments = instruments;
        this.repository = repository;
        this.catalogUrl = catalogUrl;
        var factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(15));
        factory.setReadTimeout(Duration.ofSeconds(120));
        this.client = RestClient.builder().requestFactory(factory).build();
    }

    /** Creates missing classes only. Existing instrument metadata is never overwritten. */
    public CatalogSyncResult sync() {
        byte[] archive = client.get().uri(catalogUrl).retrieve().body(byte[].class);
        return importCatalog(archive);
    }

    CatalogSyncResult importCatalog(byte[] archive) {
        var classes = parser.parse(archive);
        int created = 0;
        int existing = 0;
        int skipped = 0;
        for (var item : classes) {
            if (item.name().length() > 150) {
                skipped++;
                continue;
            }
            if (repository.findByNormalizedCode(item.code().toLowerCase(Locale.ROOT)).isPresent()) {
                existing++;
                continue;
            }
            try {
                instruments.create(item.code(), item.name(), AssetClass.INVESTMENT_FUND,
                        "BRL", null, null, null, null);
                created++;
            } catch (InstrumentAlreadyExistsException exception) {
                existing++;
            }
        }
        return new CatalogSyncResult(created, existing, skipped);
    }

    public record CatalogSyncResult(int created, int existing, int skipped) {}
}
