package com.bracco.ledgerflow.marketdata.b3;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.Reader;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Component;

/** Reads an authorized COTAHIST file supplied by the caller. */
@Component
public class B3CotahistParser {

    public List<Quote> parse(Reader input) throws IOException {
        List<Quote> quotes = new ArrayList<>();
        BufferedReader reader = new BufferedReader(input);
        String line;
        while ((line = reader.readLine()) != null) {
            if (!line.startsWith("01")) continue;
            if (line.length() != 245) {
                throw new IllegalArgumentException("Invalid COTAHIST record length");
            }
            // Initial scope is the cash market, quoted per unit in BRL.
            if (!line.substring(24, 27).equals("010")
                    || !line.substring(52, 56).trim().equals("R$")
                    || !line.substring(210, 217).equals("0000001")) continue;
            BigDecimal last = new BigDecimal(line.substring(108, 121)).movePointLeft(2);
            if (last.signum() <= 0) continue;
            String isin = line.substring(230, 242).trim();
            quotes.add(new Quote(line.substring(12, 24).trim(),
                    isin.isEmpty() ? null : isin,
                    LocalDate.parse(line.substring(2, 10), DateTimeFormatter.BASIC_ISO_DATE),
                    last));
        }
        return List.copyOf(quotes);
    }

    public record Quote(String code, String isin, LocalDate referenceDate, BigDecimal lastPrice) {}
}
