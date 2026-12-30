package com.bracco.ledgerflow.marketdata.provider.cvm;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class CvmFundCatalogArchiveParserTest {

    private final CvmFundCatalogArchiveParser parser = new CvmFundCatalogArchiveParser();

    @TempDir
    Path tempDir;

    @Test
    void countsAndStreamsFundClassAndSubclassRecordsIncludingInactiveOnes() throws Exception {
        Path archive = writeArchive(
                "registro_fundo.csv",
                "ID_Registro_Fundo;CNPJ_Fundo;Denominacao_Social;Situacao\n"
                        + "F-1;12345678000199;Fundo Exemplo;Em Funcionamento Normal\n"
                        + "F-2;12345678000270;Fundo Encerrado;Cancelada\n",
                "registro_classe.csv",
                "ID_Registro_Fundo;ID_Registro_Classe;CNPJ_Classe;Denominacao_Social;Situacao\n"
                        + "F-1;C-1;12345678000350;Classe A;Em Funcionamento Normal\n",
                "registro_subclasse.csv",
                "ID_Registro_Classe;ID_Subclasse;Denominacao_Social;Situacao\n"
                        + "C-1;S-1;Subclasse A;Em Funcionamento Normal\n");

        var counts = parser.countRecords(archive);
        var funds = new ArrayList<java.util.Map<String, String>>();
        long streamed = parser.forEachRecord(archive, "registro_fundo.csv", funds::add);

        assertEquals(2, counts.funds());
        assertEquals(1, counts.classes());
        assertEquals(1, counts.subclasses());
        assertEquals(4, counts.total());
        assertEquals(2, streamed);
        assertEquals("Cancelada", funds.get(1).get("Situacao"));
        assertTrue(funds.getFirst().containsKey("CNPJ_Fundo"));
    }

    @Test
    void parsesQuotedMultilineFieldsAndEscapedQuotesWhileStreaming() throws Exception {
        Path archive = writeArchive(
                "registro_fundo.csv",
                "ID_Registro_Fundo;Denominacao_Social\nF-1;\"Fundo \"\"Especial\"\"\ncom duas linhas\"\n",
                "registro_classe.csv", "ID_Registro_Classe\nC-1\n",
                "registro_subclasse.csv", "ID_Subclasse\nS-1\n");

        var funds = new ArrayList<java.util.Map<String, String>>();
        parser.forEachRecord(archive, "registro_fundo.csv", funds::add);

        assertEquals("Fundo \"Especial\"\ncom duas linhas", funds.getFirst().get("Denominacao_Social"));
    }

    @Test
    void rejectsArchiveMissingAnyRequiredCsv() throws Exception {
        Path archive = writeArchive(
                "registro_fundo.csv", "ID_Registro_Fundo\nF-1\n",
                "registro_classe.csv", "ID_Registro_Classe\nC-1\n");

        assertThrows(IllegalArgumentException.class, () -> parser.countRecords(archive));
    }

    private Path writeArchive(String... files) throws Exception {
        Path archive = tempDir.resolve("catalog.zip");
        try (ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(archive))) {
            for (int i = 0; i < files.length; i += 2) {
                zip.putNextEntry(new ZipEntry("cadastro/" + files[i]));
                zip.write(files[i + 1].getBytes(StandardCharsets.ISO_8859_1));
                zip.closeEntry();
            }
        }
        return archive;
    }
}
