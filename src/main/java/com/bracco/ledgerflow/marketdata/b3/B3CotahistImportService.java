package com.bracco.ledgerflow.marketdata.b3;

import com.bracco.ledgerflow.instrument.InstrumentPriceAlreadyExistsException;
import com.bracco.ledgerflow.instrument.InstrumentPriceService;
import com.bracco.ledgerflow.instrument.InstrumentStatus;
import com.bracco.ledgerflow.instrument.InvestmentInstrumentRepository;
import com.bracco.ledgerflow.instrument.PriceOrigin;
import com.bracco.ledgerflow.instrument.PriceType;
import java.io.IOException;
import java.io.Reader;
import java.time.Instant;
import java.time.ZoneId;
import java.util.Locale;
import org.springframework.stereotype.Service;

@Service
public class B3CotahistImportService {

    private static final ZoneId MARKET_ZONE = ZoneId.of("America/Sao_Paulo");
    private final B3CotahistParser parser;
    private final InvestmentInstrumentRepository instruments;
    private final InstrumentPriceService prices;

    public B3CotahistImportService(B3CotahistParser parser,
            InvestmentInstrumentRepository instruments, InstrumentPriceService prices) {
        this.parser = parser;
        this.instruments = instruments;
        this.prices = prices;
    }

    /** Imports only quotes matching an existing code and ISIN from an authorized file. */
    public ImportResult importFile(Reader reader) throws IOException {
        var quotes = parser.parse(reader);
        int imported = 0;
        int skipped = 0;
        int duplicates = 0;
        Instant observedAt = Instant.now();
        for (var quote : quotes) {
            var instrument = instruments.findByNormalizedCode(quote.code().toLowerCase(Locale.ROOT));
            if (instrument.isEmpty() || quote.isin() == null
                    || !quote.isin().equals(instrument.get().getIsin())
                    || instrument.get().getStatus() != InstrumentStatus.ACTIVE
                    || !"BRL".equals(instrument.get().getCurrency())) {
                skipped++;
                continue;
            }
            try {
                prices.importProviderPrice(instrument.get().getId(), quote.lastPrice(), "BRL",
                        "B3_COTAHIST", quote.code() + ":" + quote.referenceDate(),
                        PriceOrigin.LICENSED_PROVIDER, PriceType.MARK_TO_MARKET,
                        "COTAHIST PREULT (last trade, unit cash market)",
                        quote.referenceDate().atStartOfDay(MARKET_ZONE).toInstant(), observedAt);
                imported++;
            } catch (InstrumentPriceAlreadyExistsException exception) {
                duplicates++;
            }
        }
        return new ImportResult(imported, skipped, duplicates);
    }

    public record ImportResult(int imported, int skipped, int duplicates) {}
}
