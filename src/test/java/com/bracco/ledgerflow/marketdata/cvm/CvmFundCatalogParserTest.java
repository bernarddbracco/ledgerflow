package com.bracco.ledgerflow.marketdata.cvm;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.junit.jupiter.api.Test;

class CvmFundCatalogParserTest {

    private final CvmFundCatalogParser parser = new CvmFundCatalogParser();

    @Test
    void readsActiveClassesAndPreservesAccents() throws Exception {
        byte[] archive = archive("CNPJ_Classe;Denominacao_Social;Situacao\n"
                + "00.332.266/0001-31;\"Fundo; Imobiliário\";Em Funcionamento Normal\n"
                + "00500000000100;Cancelado;Cancelado\n");
        var classes = parser.parse(archive);
        assertThat(classes).containsExactly(
                new CvmFundCatalogParser.FundClass("CVM-00332266000131", "Fundo; Imobiliário"));
    }

    @Test
    void rejectsConflictingNamesForTheSameClass() throws Exception {
        byte[] archive = archive("CNPJ_Classe;Denominacao_Social;Situacao\n"
                + "00332266000131;A;Em Funcionamento Normal\n"
                + "00332266000131;B;Em Funcionamento Normal\n");
        assertThatThrownBy(() -> parser.parse(archive)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void rejectsMissingColumns() throws Exception {
        byte[] archive = archive("CNPJ_Classe;Other\n00332266000131;A\n");
        assertThatThrownBy(() -> parser.parse(archive)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void linksSubclassesEvenWhenTheyAppearFirstInTheArchive() throws Exception {
        var bytes = new ByteArrayOutputStream();
        try (var zip = new ZipOutputStream(bytes)) {
            zip.putNextEntry(new ZipEntry("registro_subclasse.csv"));
            zip.write(("ID_Registro_Classe;ID_Subclasse;Denominacao_Social;Situacao\n"
                    + "42;ABC123;\"Subclasse\nEspecial\";Em Funcionamento Normal\n")
                    .getBytes(StandardCharsets.ISO_8859_1));
            zip.closeEntry();
            zip.putNextEntry(new ZipEntry("registro_classe.csv"));
            zip.write(("ID_Registro_Classe;CNPJ_Classe;Denominacao_Social;Situacao\n"
                    + "42;00332266000131;Classe;Em Funcionamento Normal\n")
                    .getBytes(StandardCharsets.ISO_8859_1));
            zip.closeEntry();
        }
        assertThat(parser.parse(bytes.toByteArray())).containsExactly(
                new CvmFundCatalogParser.FundClass("CVM-00332266000131", "Classe"),
                new CvmFundCatalogParser.FundClass("CVM-00332266000131-ABC123", "Subclasse\nEspecial"));
    }

    private byte[] archive(String csv) throws Exception {
        var bytes = new ByteArrayOutputStream();
        try (var zip = new ZipOutputStream(bytes)) {
            zip.putNextEntry(new ZipEntry("registro_classe.csv"));
            zip.write(csv.getBytes(StandardCharsets.ISO_8859_1));
            zip.closeEntry();
        }
        return bytes.toByteArray();
    }
}
