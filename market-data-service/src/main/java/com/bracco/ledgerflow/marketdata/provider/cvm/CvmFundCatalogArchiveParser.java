package com.bracco.ledgerflow.marketdata.provider.cvm;

import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import org.springframework.stereotype.Component;

/** Parses all three official CVM registration CSVs without filtering inactive records. */
@Component
public class CvmFundCatalogArchiveParser {

    private static final List<String> EXPECTED_FILES = List.of(
            "registro_fundo.csv", "registro_classe.csv", "registro_subclasse.csv");

    public CatalogArchive parse(byte[] archive) {
        if (archive == null || archive.length == 0) {
            throw new IllegalArgumentException("CVM fund catalogue archive is empty");
        }
        Map<String, byte[]> csvFiles = unzip(archive);
        for (String expected : EXPECTED_FILES) {
            if (!csvFiles.containsKey(expected)) {
                throw new IllegalArgumentException("CVM catalogue archive is missing " + expected);
            }
        }
        Charset charset = StandardCharsets.ISO_8859_1;
        return new CatalogArchive(
                parseCsv(csvFiles.get("registro_fundo.csv"), charset),
                parseCsv(csvFiles.get("registro_classe.csv"), charset),
                parseCsv(csvFiles.get("registro_subclasse.csv"), charset));
    }

    private Map<String, byte[]> unzip(byte[] archive) {
        Map<String, byte[]> result = new LinkedHashMap<>();
        try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(archive))) {
            ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                if (entry.isDirectory()) continue;
                String filename = entry.getName().substring(entry.getName().lastIndexOf('/') + 1)
                        .toLowerCase(Locale.ROOT);
                if (!EXPECTED_FILES.contains(filename)) continue;
                result.put(filename, zip.readAllBytes());
            }
        } catch (IOException exception) {
            throw new IllegalArgumentException("Unable to read CVM catalogue ZIP", exception);
        }
        return result;
    }

    private List<Map<String, String>> parseCsv(byte[] bytes, Charset charset) {
        List<Map<String, String>> rows = new ArrayList<>();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(
                new ByteArrayInputStream(bytes), charset))) {
            List<String> header = fields(readRecord(reader));
            if (header.isEmpty()) throw new IllegalArgumentException("CVM CSV has no header");
            String line;
            while ((line = readRecord(reader)) != null) {
                if (line.isBlank()) continue;
                List<String> values = fields(line);
                if (values.size() != header.size()) {
                    throw new IllegalArgumentException("CVM CSV row has " + values.size()
                            + " fields; expected " + header.size());
                }
                Map<String, String> row = new LinkedHashMap<>();
                for (int i = 0; i < header.size(); i++) {
                    row.put(header.get(i), values.get(i));
                }
                rows.add(Map.copyOf(row));
            }
        } catch (IOException exception) {
            throw new IllegalArgumentException("Unable to parse CVM CSV", exception);
        }
        return List.copyOf(rows);
    }

    private String readRecord(BufferedReader reader) throws IOException {
        String first = reader.readLine();
        if (first == null) return null;
        StringBuilder record = new StringBuilder(first);
        boolean quoted = false;
        for (int i = 0; i < record.length(); i++) {
            char ch = record.charAt(i);
            if (ch == '"') {
                if (quoted && i + 1 < record.length() && record.charAt(i + 1) == '"') i++;
                else quoted = !quoted;
            }
        }
        while (quoted) {
            String next = reader.readLine();
            if (next == null) throw new IllegalArgumentException("Unclosed quoted field in CVM CSV");
            record.append('\n').append(next);
            for (int i = 0; i < next.length(); i++) {
                char ch = next.charAt(i);
                if (ch == '"') {
                    if (quoted && i + 1 < next.length() && next.charAt(i + 1) == '"') i++;
                    else quoted = !quoted;
                }
            }
        }
        return record.toString();
    }

    private List<String> fields(String line) {
        List<String> result = new ArrayList<>();
        StringBuilder field = new StringBuilder();
        boolean quoted = false;
        for (int i = 0; i < line.length(); i++) {
            char ch = line.charAt(i);
            if (ch == '"') {
                if (quoted && i + 1 < line.length() && line.charAt(i + 1) == '"') {
                    field.append('"');
                    i++;
                } else quoted = !quoted;
            } else if (ch == ';' && !quoted) {
                result.add(field.toString().trim());
                field.setLength(0);
            } else {
                field.append(ch);
            }
        }
        if (quoted) throw new IllegalArgumentException("Unclosed quoted field in CVM CSV");
        result.add(field.toString().trim());
        if (!result.isEmpty()) result.set(0, result.get(0).replace("\uFEFF", ""));
        return result;
    }

    public record CatalogArchive(
            List<Map<String, String>> funds,
            List<Map<String, String>> classes,
            List<Map<String, String>> subclasses) {}
}
