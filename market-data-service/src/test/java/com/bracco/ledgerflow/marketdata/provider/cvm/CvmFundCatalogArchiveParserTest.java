package com.bracco.ledgerflow.marketdata.provider.cvm;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.junit.jupiter.api.Test;

class CvmFundCatalogArchiveParserTest {

    private final CvmFundCatalogArchiveParser parser = new CvmFundCatalogArchiveParser();

    @Test
    void parsesFundClassAndSubclassAndKeepsInactiveRecords() throws Exception {
        byte[] archive = zip(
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

        var result = parser.parse(archive);

        assertEquals(2, result.funds().size());
        assertEquals(1, result.classes().size());
        assertEquals(1, result.subclasses().size());
        assertEquals("Cancelada", result.funds().get(1).get("Situacao"));
        assertEquals("S-1", result.subclasses().getFirst().get("ID_Subclasse"));
        assertTrue(result.funds().getFirst().containsKey("CNPJ_Fundo"));
    }

    private byte[] zip(String... files) throws Exception {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(output)) {
            for (int i = 0; i < files.length; i += 2) {
                zip.putNextEntry(new ZipEntry(files[i]));
                zip.write(files[i + 1].getBytes(StandardCharsets.ISO_8859_1));
                zip.closeEntry();
            }
        }
        return output.toByteArray();
    }
}
