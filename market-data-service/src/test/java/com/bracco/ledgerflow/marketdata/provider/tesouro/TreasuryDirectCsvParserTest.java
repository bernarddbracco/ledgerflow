package com.bracco.ledgerflow.marketdata.provider.tesouro;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;

class TreasuryDirectCsvParserTest {

    private final TreasuryDirectCsvParser parser = new TreasuryDirectCsvParser();

    @Test
    void shouldParseBrazilianCsvAndReturnOnlyLatestReferenceDate() {
        String csv = """
                Tipo Titulo;Data Vencimento;Data Base;Taxa Compra Manha;Taxa Venda Manha;PU Compra Manha;PU Venda Manha;PU Base Manha
                Tesouro IPCA+;15/05/2035;23/12/2026;6,50;6,60;1.234,56;1.220,00;1.225,55
                Tesouro Selic;01/03/2030;26/12/2026;0,05;0,08;18.100,12;18.050,10;18.075,30
                Tesouro Prefixado;01/01/2033;26/12/2026;13,25;13,30;700,00;695,00;697,50
                """;

        List<TreasuryDirectQuote> quotes = parser.parseLatestQuotes(csv);

        assertEquals(2, quotes.size());
        assertEquals(LocalDate.of(2026, 12, 26), quotes.getFirst().referenceDate());
        assertEquals(new BigDecimal("18075.30"), quotes.getFirst().markToMarketPrice());
        assertEquals(new BigDecimal("0.05"), quotes.getFirst().purchaseRate());
        assertEquals(new BigDecimal("18100.12"), quotes.getFirst().purchasePrice());
    }

    @Test
    void shouldHandleQuotedFieldsAndUtf8Bom() {
        String csv = "\uFEFFTipo Titulo;Data Vencimento;Data Base;Taxa Compra Manha;Taxa Venda Manha;PU Compra Manha;PU Venda Manha;PU Base Manha\n"
                + "\"Tesouro IPCA+; série especial\";15/05/2035;26/12/2026;6,50;6,60;1.234,56;1.220,00;1.225,55";

        List<TreasuryDirectQuote> quotes = parser.parseLatestQuotes(csv);

        assertEquals("Tesouro IPCA+; série especial", quotes.getFirst().title());
    }

    @Test
    void shouldRejectCsvWithMissingRequiredColumn() {
        String csv = "Tipo Titulo;Data Vencimento;Data Base\nTesouro Selic;01/03/2030;26/12/2026";

        assertThrows(IllegalArgumentException.class, () -> parser.parseLatestQuotes(csv));
    }

    @Test
    void shouldRejectMalformedDateInsteadOfImportingIncorrectPrice() {
        String csv = """
                Tipo Titulo;Data Vencimento;Data Base;Taxa Compra Manha;Taxa Venda Manha;PU Compra Manha;PU Venda Manha;PU Base Manha
                Tesouro Selic;2030-03-01;26/12/2026;0,05;0,08;18.100,12;18.050,10;18.075,30
                """;

        assertThrows(IllegalArgumentException.class, () -> parser.parseLatestQuotes(csv));
    }
}
