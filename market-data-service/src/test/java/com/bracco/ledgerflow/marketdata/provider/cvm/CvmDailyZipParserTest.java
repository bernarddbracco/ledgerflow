package com.bracco.ledgerflow.marketdata.provider.cvm;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.junit.jupiter.api.Test;

class CvmDailyZipParserTest {

    private final CvmDailyZipParser parser = new CvmDailyZipParser();

    @Test
    void parsesAllDatesAndPreservesFundClassAndSubclassIdentifiers() throws Exception {
        String csv = "DT_COMPTC;CNPJ_FUNDO;CNPJ_FUNDO_CLASSE;ID_SUBCLASSE;VL_QUOTA;VL_PATRIM_LIQ;CAPTC_DIA;RESG_DIA;NR_COTST\n"
                + "01/12/2026;12345678000199;12345678000270;SUB-01;1.2345;1000000;1000;500;42\n"
                + "02/12/2026;12345678000199;12345678000270;SUB-01;1.2350;1010000;2000;600;43\n";
        byte[] zipBytes = zip(csv);

        var observations = parser.parseAllDays(zipBytes);

        assertEquals(2, observations.size());
        assertEquals("12345678000270", observations.getFirst().cnpj());
        assertEquals("12345678000199", observations.getFirst().fundCnpj());
        assertEquals("SUB-01", observations.getFirst().subclassId());
        assertEquals("SUBCLASS", observations.getFirst().entityType());
        assertEquals(42L, observations.getFirst().shareholderCount());
        assertEquals(1, parser.parseLatestDay(zipBytes).size());
    }

    private byte[] zip(String csv) throws Exception {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(output)) {
            zip.putNextEntry(new ZipEntry("inf_diario_fi_202612.csv"));
            zip.write(csv.getBytes(StandardCharsets.ISO_8859_1));
            zip.closeEntry();
        }
        return output.toByteArray();
    }
}
