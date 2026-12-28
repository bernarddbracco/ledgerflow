package com.bracco.ledgerflow.marketdata.provider.b3;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.junit.jupiter.api.Test;

class B3CotahistParserTest {

    private final B3CotahistParser parser = new B3CotahistParser();

    @Test
    void parsesSpotMarketClosingPriceFromOfficialFixedWidthRecord() throws Exception {
        byte[] archive = zip(record("20261228", "02", "PETR4", "010", "PETROBRAS", "ON", "R$", "000000003456", "0000001", "BRPETRACNPR6"));
        List<B3CotahistQuote> quotes = new ArrayList<>();

        long count = parser.parseZip(archive, quotes::add);

        assertThat(count).isEqualTo(1);
        assertThat(quotes).singleElement().satisfies(quote -> {
            assertThat(quote.ticker()).isEqualTo("PETR4");
            assertThat(quote.closingPrice()).hasToString("34.56");
            assertThat(quote.currency()).isEqualTo("BRL");
            assertThat(quote.isin()).isEqualTo("BRPETRACNPR6");
        });
    }

    @Test
    void ignoresFractionalMarketAndNonQuoteRecords() throws Exception {
        String spot = record("20261228", "02", "PETR4", "010", "PETROBRAS", "ON", "R$", "000000003456", "0000001", "BRPETRACNPR6");
        String fractional = record("20261228", "02", "PETR4", "020", "PETROBRAS", "ON", "R$", "000000003456", "0000001", "BRPETRACNPR6");
        String header = "00" + " ".repeat(243);
        byte[] archive = zip(header + "\n" + fractional + "\n" + spot + "\n" + "99" + " ".repeat(243));

        List<B3CotahistQuote> quotes = new ArrayList<>();
        long count = parser.parseZip(archive, quotes::add);

        assertThat(count).isEqualTo(1);
        assertThat(quotes).hasSize(1);
    }

    private byte[] zip(String contents) throws Exception {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(bytes)) {
            zip.putNextEntry(new ZipEntry("COTAHIST.TXT"));
            zip.write(contents.getBytes(StandardCharsets.ISO_8859_1));
            zip.closeEntry();
        }
        return bytes.toByteArray();
    }

    private String record(String date, String bdi, String ticker, String market, String issuer,
            String specification, String currency, String close, String factor, String isin) {
        char[] chars = " ".repeat(245).toCharArray();
        put(chars, 0, 2, "01");
        put(chars, 2, 10, date);
        put(chars, 10, 12, bdi);
        put(chars, 12, 24, ticker);
        put(chars, 24, 27, market);
        put(chars, 27, 39, issuer);
        put(chars, 39, 49, specification);
        put(chars, 52, 56, currency);
        put(chars, 108, 121, close);
        put(chars, 210, 217, factor);
        put(chars, 230, 242, isin);
        return new String(chars);
    }

    private void put(char[] target, int start, int end, String value) {
        String padded = value.length() > end - start ? value.substring(0, end - start)
                : String.format("%-" + (end - start) + "s", value);
        if (start == 108 || start == 210) padded = String.format("%" + (end - start) + "s", value);
        for (int i = start; i < end; i++) target[i] = padded.charAt(i - start);
    }
}
