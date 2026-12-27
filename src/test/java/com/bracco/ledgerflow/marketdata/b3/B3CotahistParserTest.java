package com.bracco.ledgerflow.marketdata.b3;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.StringReader;
import java.math.BigDecimal;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;

class B3CotahistParserTest {
    private final B3CotahistParser parser = new B3CotahistParser();

    @Test
    void readsUnitCashMarketQuotes() throws Exception {
        String line = record("010", "0000001");
        var quotes = parser.parse(new StringReader("00header\n" + line + "\n99trailer"));
        assertThat(quotes).hasSize(1);
        assertThat(quotes.getFirst().code()).isEqualTo("PETR4");
        assertThat(quotes.getFirst().isin()).isEqualTo("BRPETRACNPR6");
        assertThat(quotes.getFirst().referenceDate()).isEqualTo(LocalDate.of(2026, 12, 23));
        assertThat(quotes.getFirst().lastPrice()).isEqualByComparingTo(new BigDecimal("35.42"));
    }

    @Test
    void skipsOtherMarketsAndLotQuotations() throws Exception {
        assertThat(parser.parse(new StringReader(record("020", "0000001") + "\n"
                + record("010", "0001000")))).isEmpty();
    }

    @Test
    void rejectsTruncatedQuoteRecords() {
        assertThatThrownBy(() -> parser.parse(new StringReader("0120261223")))
                .isInstanceOf(IllegalArgumentException.class);
    }

    private String record(String market, String factor) {
        StringBuilder line = new StringBuilder(" ".repeat(245));
        line.replace(0, 2, "01");
        line.replace(2, 10, "20261223");
        line.replace(12, 24, "PETR4       ");
        line.replace(24, 27, market);
        line.replace(52, 56, "R$  ");
        line.replace(108, 121, "0000000003542");
        line.replace(210, 217, factor);
        line.replace(230, 242, "BRPETRACNPR6");
        return line.toString();
    }
}
