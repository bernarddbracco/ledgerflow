package com.bracco.ledgerflow.marketdata.provider.cvm;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import org.springframework.stereotype.Component;

/** Streams the official CVM registration CSVs without retaining the catalogue in heap. */
@Component
public class CvmFundCatalogArchiveParser {

    private static final List<String> EXPECTED_FILES = List.of(
            "registro_fundo.csv", "registro_classe.csv", "registro_subclasse.csv");
    private static final Charset CSV_CHARSET = StandardCharsets.ISO_8859_1;

    /**
     * Counts records in a first streaming pass so import progress can expose a stable total.
     * Only a single line/record is held in memory at a time.
     */
    public CatalogCounts countRecords(Path archive) {
        try (ZipFile zip = new ZipFile(archive.toFile())) {
            Map<String, ZipEntry> entries = expectedEntries(zip);
            return new CatalogCounts(
                    countCsvRecords(zip, entries.get("registro_fundo.csv")),
                    countCsvRecords(zip, entries.get("registro_classe.csv")),
                    countCsvRecords(zip, entries.get("registro_subclasse.csv")));
        } catch (IOException exception) {
            throw new IllegalArgumentException("Unable to read CVM catalogue ZIP", exception);
        }
    }

    /** Streams one CSV and sends each parsed row to the consumer; rows are never accumulated. */
    public long forEachRecord(Path archive, String filename, Consumer<Map<String, String>> consumer) {
        if (!EXPECTED_FILES.contains(filename)) {
            throw new IllegalArgumentException("Unexpected CVM catalogue CSV: " + filename);
        }
        try (ZipFile zip = new ZipFile(archive.toFile())) {
            ZipEntry entry = expectedEntries(zip).get(filename);
            try (InputStream input = zip.getInputStream(entry);
                    BufferedReader reader = new BufferedReader(new InputStreamReader(input, CSV_CHARSET))) {
                List<String> header = fields(readRecord(reader));
                if (header.isEmpty()) throw new IllegalArgumentException("CVM CSV has no header");
                long count = 0;
                String record;
                while ((record = readRecord(reader)) != null) {
                    if (record.isBlank()) continue;
                    List<String> values = fields(record);
                    if (values.size() != header.size()) {
                        throw new IllegalArgumentException("CVM CSV row has " + values.size()
                                + " fields; expected " + header.size());
                    }
                    Map<String, String> row = new LinkedHashMap<>();
                    for (int i = 0; i < header.size(); i++) row.put(header.get(i), values.get(i));
                    consumer.accept(Map.copyOf(row));
                    count++;
                }
                return count;
            }
        } catch (IOException exception) {
            throw new IllegalArgumentException("Unable to stream CVM CSV " + filename, exception);
        }
    }

    private Map<String, ZipEntry> expectedEntries(ZipFile zip) {
        Map<String, ZipEntry> entries = new LinkedHashMap<>();
        var enumeration = zip.entries();
        while (enumeration.hasMoreElements()) {
            ZipEntry entry = enumeration.nextElement();
            if (entry.isDirectory()) continue;
            String filename = entry.getName().substring(entry.getName().lastIndexOf('/') + 1)
                    .toLowerCase(Locale.ROOT);
            if (EXPECTED_FILES.contains(filename)) entries.put(filename, entry);
        }
        for (String expected : EXPECTED_FILES) {
            if (!entries.containsKey(expected)) {
                throw new IllegalArgumentException("CVM catalogue archive is missing " + expected);
            }
        }
        return entries;
    }

    private long countCsvRecords(ZipFile zip, ZipEntry entry) throws IOException {
        try (InputStream input = zip.getInputStream(entry);
                BufferedReader reader = new BufferedReader(new InputStreamReader(input, CSV_CHARSET))) {
            if (readRecord(reader) == null) throw new IllegalArgumentException("CVM CSV has no header");
            long count = 0;
            String record;
            while ((record = readRecord(reader)) != null) {
                if (!record.isBlank()) count++;
            }
            return count;
        }
    }

    private String readRecord(BufferedReader reader) throws IOException {
        String first = reader.readLine();
        if (first == null) return null;
        StringBuilder record = new StringBuilder(first);
        boolean quoted = quoteState(first, false);
        while (quoted) {
            String next = reader.readLine();
            if (next == null) throw new IllegalArgumentException("Unclosed quoted field in CVM CSV");
            record.append('\n').append(next);
            quoted = quoteState(next, quoted);
        }
        return record.toString();
    }

    private boolean quoteState(String line, boolean quoted) {
        for (int i = 0; i < line.length(); i++) {
            if (line.charAt(i) == '"') {
                if (quoted && i + 1 < line.length() && line.charAt(i + 1) == '"') i++;
                else quoted = !quoted;
            }
        }
        return quoted;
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

    public record CatalogCounts(long funds, long classes, long subclasses) {
        public long total() { return funds + classes + subclasses; }
    }
}
