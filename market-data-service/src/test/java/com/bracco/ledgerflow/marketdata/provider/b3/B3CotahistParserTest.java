package com.bracco.ledgerflow.marketdata.provider.b3;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.junit.jupiter.api.Test;

class B3CotahistParserTest {

    private final B3CotahistParser parser = new B3CotahistParser();

    @Test
    void parsesAuthorizedTxtCashMarketQuotes() throws Exception {
        List<B3CotahistQuote> quotes = new ArrayList<>();

        long count = parser.parse(new ByteArrayInputStream(
                ("00header\n" + record("010", "0000001") + "\n99trailer").getBytes(StandardCharsets.ISO_8859_1)),
                "COTAHIST_A2026.TXT", quotes::add);

        assertThat(count).isEqualTo(1);
        assertThat(quotes).singleElement().satisfies(quote -> {
            assertThat(quote.ticker()).isEqualTo("PETR4");
            assertThat(quote.isin()).isEqualTo("BRPETRACNPR6");
            assertThat(quote.referenceDate()).isEqualTo(java.time.LocalDate.of(2026, 12, 23));
            assertThat(quote.closingPrice()).hasToString("35.42");
            assertThat(quote.currency()).isEqualTo("BRL");
        });
    }

    @Test
    void parsesAuthorizedZipAndIgnoresOtherMarketsAndQuotationFactors() throws Exception {
        byte[] zip = zip("00header\n" + record("020", "0000001") + "\n"
                + record("010", "0001000") + "\n" + record("010", "0000001") + "\n99trailer");
        List<B3CotahistQuote> quotes = new ArrayList<>();

        long count = parser.parse(new ByteArrayInputStream(zip), "COTAHIST_A2026.ZIP", quotes::add);

        assertThat(count).isEqualTo(1);
        assertThat(quotes).hasSize(1);
    }

    @Test
    void rejectsTruncatedQuoteRecords() {
        assertThatThrownBy(() -> parser.parse(
                new ByteArrayInputStream("01truncated".getBytes(StandardCharsets.ISO_8859_1)),
                "COTAHIST.TXT", ignored -> {}))
                .isInstanceOf(IllegalArgumentException.class);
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

    private String record(String market, String factor) {
        char[] chars = " ".repeat(245).toCharArray();
        put(chars, 0, 2, "01");
        put(chars, 2, 10, "20261223");
        put(chars, 10, 12, "02");
        put(chars, 12, 24, "PETR4");
        put(chars, 24, 27, market);
        put(chars, 27, 39, "PETROBRAS");
        put(chars, 39, 49, "ON");
        put(chars, 52, 56, "R$");
        put(chars, 108, 121, "0000000003542");
        put(chars, 210, 217, factor);
        put(chars, 230, 242, "BRPETRACNPR6");
        return new String(chars);
    }

    private void put(char[] target, int start, int end, String value) {
        String padded = start == 108 || start == 210
                ? String.format("%" + (end - start) + "s", value)
                : String.format("%-" + (end - start) + "s", value);
        for (int i = start; i < end; i++) target[i] = padded.charAt(i - start);
    }
}
