package com.bracco.ledgerflow.marketdata.provider.b3;

import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.math.BigDecimal;
import java.nio.charset.Charset;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Set;
import java.util.function.Consumer;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import org.springframework.stereotype.Component;

/** Streaming parser for B3's official 245-byte fixed-width COTAHIST records. */
@Component
public class B3CotahistParser {

    private static final Charset FILE_CHARSET = Charset.forName("ISO-8859-1");
    private static final DateTimeFormatter DATE = DateTimeFormatter.BASIC_ISO_DATE;
    private static final Set<String> SPOT_BDI_CODES = Set.of("02", "05", "06", "07", "08", "12", "58");

    public long parseZip(byte[] archive, Consumer<B3CotahistQuote> consumer) {
        if (archive == null || archive.length < 4) {
            throw new IllegalArgumentException("B3 COTAHIST ZIP is empty or truncated");
        }
        long parsed = 0;
        boolean foundTextFile = false;
        try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(archive), FILE_CHARSET)) {
            ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                if (entry.isDirectory()) continue;
                foundTextFile = true;
                try (BufferedReader reader = new BufferedReader(new InputStreamReader(zip, FILE_CHARSET))) {
                    String line;
                    while ((line = reader.readLine()) != null) {
                        if (line.length() < 245 || !"01".equals(line.substring(0, 2))) continue;
                        if (!"010".equals(line.substring(24, 27))) continue;
                        String bdi = line.substring(10, 12);
                        if (!SPOT_BDI_CODES.contains(bdi)) continue;

                        String ticker = line.substring(12, 24).trim();
                        if (ticker.isBlank()) continue;
                        String rawPrice = line.substring(108, 121).trim();
                        if (rawPrice.isBlank() || !rawPrice.chars().allMatch(Character::isDigit)) continue;
                        BigDecimal close = new BigDecimal(rawPrice).movePointLeft(2);
                        String rawFactor = line.substring(210, 217).trim();
                        int quotationFactor = rawFactor.isBlank() ? 1 : Integer.parseInt(rawFactor);
                        if (quotationFactor > 1) close = close.divide(BigDecimal.valueOf(quotationFactor));

                        String rawCurrency = line.substring(52, 56).trim().toUpperCase();
                        String currency = rawCurrency.contains("US") ? "USD"
                                : rawCurrency.contains("EUR") ? "EUR" : "BRL";
                        String rawIsin = line.substring(230, 242).trim();
                        String isin = rawIsin.isBlank() || rawIsin.chars().allMatch(ch -> ch == '0')
                                ? null : rawIsin;
                        B3CotahistQuote quote = new B3CotahistQuote(
                                LocalDate.parse(line.substring(2, 10), DATE),
                                ticker,
                                bdi,
                                line.substring(24, 27),
                                line.substring(27, 39).trim(),
                                line.substring(39, 49).trim(),
                                currency,
                                close,
                                isin);
                        if (close.signum() > 0) {
                            consumer.accept(quote);
                            parsed++;
                        }
                    }
                }
                break;
            }
        } catch (IOException | RuntimeException exception) {
            throw new IllegalStateException("Unable to parse B3 COTAHIST archive", exception);
        }
        if (!foundTextFile) throw new IllegalStateException("B3 COTAHIST archive contains no text file");
        return parsed;
    }
}
