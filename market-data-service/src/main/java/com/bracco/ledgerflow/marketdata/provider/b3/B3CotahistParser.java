package com.bracco.ledgerflow.marketdata.provider.b3;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.math.BigDecimal;
import java.nio.charset.Charset;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import org.springframework.stereotype.Component;

/** Streaming parser for an authorized B3 COTAHIST TXT or ZIP file (245-byte records). */
@Component
public class B3CotahistParser {

    private static final Charset FILE_CHARSET = Charset.forName("ISO-8859-1");
    private static final DateTimeFormatter DATE = DateTimeFormatter.BASIC_ISO_DATE;

    public long parse(InputStream source, String fileName, Consumer<B3CotahistQuote> consumer) throws IOException {
        if (fileName != null && fileName.toLowerCase(Locale.ROOT).endsWith(".zip")) {
            return parseZip(source, consumer);
        }
        return parseReader(new BufferedReader(new InputStreamReader(source, FILE_CHARSET)), consumer);
    }

    private long parseZip(InputStream source, Consumer<B3CotahistQuote> consumer) throws IOException {
        long count = 0;
        boolean foundTextFile = false;
        try (ZipInputStream zip = new ZipInputStream(source, FILE_CHARSET)) {
            ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                if (entry.isDirectory() || !entry.getName().toLowerCase(Locale.ROOT).endsWith(".txt")) continue;
                foundTextFile = true;
                count = parseReader(new BufferedReader(new InputStreamReader(zip, FILE_CHARSET)), consumer);
                break;
            }
        }
        if (!foundTextFile) {
            throw new IllegalArgumentException("COTAHIST ZIP does not contain a TXT file");
        }
        return count;
    }

    private long parseReader(BufferedReader reader, Consumer<B3CotahistQuote> consumer) throws IOException {
        long count = 0;
        String line;
        while ((line = reader.readLine()) != null) {
            if (!line.startsWith("01")) continue;
            if (line.length() != 245) {
                throw new IllegalArgumentException("Invalid COTAHIST record length: expected 245 bytes");
            }

            // Preserve the approved import scope: cash market, BRL, quoted per unit.
            if (!"010".equals(line.substring(24, 27))
                    || !"R$".equals(line.substring(52, 56).trim())
                    || !"0000001".equals(line.substring(210, 217))) {
                continue;
            }

            String ticker = line.substring(12, 24).trim();
            if (ticker.isBlank()) continue;
            BigDecimal closingPrice = new BigDecimal(line.substring(108, 121)).movePointLeft(2);
            if (closingPrice.signum() <= 0) continue;

            String isinValue = line.substring(230, 242).trim();
            String isin = isinValue.isBlank() ? null : isinValue;
            B3CotahistQuote quote = new B3CotahistQuote(
                    LocalDate.parse(line.substring(2, 10), DATE),
                    ticker,
                    line.substring(10, 12),
                    line.substring(24, 27),
                    line.substring(27, 39).trim(),
                    line.substring(39, 49).trim(),
                    "BRL",
                    closingPrice,
                    isin);
            consumer.accept(quote);
            count++;
        }
        return count;
    }
}
