package com.bracco.ledgerflow.marketdata.cvm;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.junit.jupiter.api.Test;

class CvmFundDailyZipParserTest {

    private final CvmFundDailyZipParser parser = new CvmFundDailyZipParser();

    @Test
    void shouldParseLegacyCnpjLayoutAndFilterToRegisteredFunds() throws IOException {
        String csv = """
                CNPJ_FUNDO;DT_COMPTC;VL_QUOTA
                12.345.678/0001-90;2026-12-01;1.23456789
                98.765.432/0001-10;2026-12-01;2.50000000
                """;

        List<CvmFundDailyQuote> quotes = parser.parse(zip(csv), Set.of("cvm-12345678000190"));

        assertEquals(1, quotes.size());
        assertEquals("CVM-12345678000190", quotes.getFirst().instrumentCode());
        assertEquals("1.23456789", quotes.getFirst().nav().toPlainString());
    }

    @Test
    void shouldParseCvm175ClassAndSubclassLayout() throws IOException {
        String csv = """
                TP_FUNDO_CLASSE;CNPJ_FUNDO_CLASSE;ID_SUBCLASSE;DT_COMPTC;VL_QUOTA
                FIF;12.345.678/0001-90;0007;2026-12-02;1.987654321
                """;

        List<CvmFundDailyQuote> quotes = parser.parse(zip(csv), Set.of("cvm-12345678000190-0007"));

        assertEquals(1, quotes.size());
        assertEquals("CVM-12345678000190-0007", quotes.getFirst().instrumentCode());
        assertEquals("1.987654321", quotes.getFirst().nav().toPlainString());
    }

    @Test
    void shouldIgnoreNonPositiveNavAndUnregisteredFunds() throws IOException {
        String csv = """
                CNPJ_FUNDO;DT_COMPTC;VL_QUOTA
                12.345.678/0001-90;2026-12-01;0
                98.765.432/0001-10;2026-12-01;2.50
                """;

        List<CvmFundDailyQuote> quotes = parser.parse(zip(csv), Set.of("cvm-12345678000190"));

        assertEquals(0, quotes.size());
    }

    @Test
    void shouldRejectZipWithoutCsv() throws IOException {
        assertThrows(IllegalArgumentException.class, () -> parser.parse(zipEntry("readme.txt", "metadata"), Set.of("cvm-12345678000190")));
    }

    private byte[] zip(String csv) throws IOException {
        return zipEntry("inf_diario_fi_202612.csv", csv);
    }

    private byte[] zipEntry(String name, String value) throws IOException {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(output)) {
            zip.putNextEntry(new ZipEntry(name));
            zip.write(value.getBytes(StandardCharsets.UTF_8));
            zip.closeEntry();
        }
        return output.toByteArray();
    }
}
