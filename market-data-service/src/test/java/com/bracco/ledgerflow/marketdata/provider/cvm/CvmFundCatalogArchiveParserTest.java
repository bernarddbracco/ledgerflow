package com.bracco.ledgerflow.marketdata.provider.cvm;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class CvmFundCatalogArchiveParserTest {

    private final CvmFundCatalogArchiveParser parser = new CvmFundCatalogArchiveParser();

    @TempDir
    Path tempDir;

    @Test
    void streamsAllCatalogueFilesAndKeepsInactiveRecords() throws Exception {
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

        var funds = read(archive, "registro_fundo.csv");
        var classes = read(archive, "registro_classe.csv");
        var subclasses = read(archive, "registro_subclasse.csv");

        assertEquals(2, funds.size());
        assertEquals(1, classes.size());
        assertEquals(1, subclasses.size());
        assertEquals("Cancelada", funds.get(1).get("Situacao"));
        assertEquals("S-1", subclasses.getFirst().get("ID_Subclasse"));
        assertTrue(funds.getFirst().containsKey("CNPJ_Fundo"));
    }

    @Test
    void parsesQuotedMultilineFieldsAndEscapedQuotesWhileStreaming() throws Exception {
        Path archive = writeArchive(
                "registro_fundo.csv",
                "ID_Registro_Fundo;Denominacao_Social\nF-1;\"Fundo \"\"Especial\"\"\ncom duas linhas\"\n",
                "registro_classe.csv", "ID_Registro_Classe\nC-1\n",
                "registro_subclasse.csv", "ID_Subclasse\nS-1\n");

        var funds = read(archive, "registro_fundo.csv");

        assertEquals("Fundo \"Especial\"\ncom duas linhas", funds.getFirst().get("Denominacao_Social"));
    }

    @Test
    void rejectsArchiveMissingAnyRequiredCsv() throws Exception {
        Path archive = writeArchive(
                "registro_fundo.csv", "ID_Registro_Fundo\nF-1\n",
                "registro_classe.csv", "ID_Registro_Classe\nC-1\n");

        assertThrows(IllegalArgumentException.class, () -> read(archive, "registro_fundo.csv"));
    }

    private ArrayList<Map<String, String>> read(Path archive, String filename) throws Exception {
        var rows = new ArrayList<Map<String, String>>();
        try (InputStream input = Files.newInputStream(archive)) {
            long count = parser.forEachRecord(input, filename, rows::add);
            assertEquals(rows.size(), count);
        }
        return rows;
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

    @Test
    void preservesQuoteCharactersInsideUnquotedFields() throws Exception {
        Path archive = writeArchive(
                "registro_fundo.csv",
                "ID;NOME;ATIVO\\n1;Fundo \\"Especial\\";Sim\\n",
                "registro_classe.csv", "ID_Registro_Classe\\nC-1\\n",
                "registro_subclasse.csv", "ID_Subclasse\\nS-1\\n");

        var rows = read(archive, "registro_fundo.csv");

        assertEquals(1, rows.size());
        assertEquals("Fundo \\"Especial\\"", rows.getFirst().get("NOME"));
    }

}
