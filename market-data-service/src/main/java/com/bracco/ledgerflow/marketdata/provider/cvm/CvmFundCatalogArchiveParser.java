package com.bracco.ledgerflow.marketdata.provider.cvm;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import org.springframework.stereotype.Component;

/** Streams CVM registration CSV records directly from the ZIP response. */
@Component
public class CvmFundCatalogArchiveParser {

    private static final List<String> EXPECTED_FILES = List.of(
            "registro_fundo.csv", "registro_classe.csv", "registro_subclasse.csv");

    /**
     * Streams the requested CSV from a ZIP input. Other entries are skipped without buffering.
     * The consumer receives one row at a time; the parser never accumulates the catalogue.
     */
    public long forEachRecord(InputStream archive, String filename, Consumer<Map<String, String>> consumer) {
        if (!EXPECTED_FILES.contains(filename)) {
            throw new IllegalArgumentException("Unexpected CVM catalogue CSV: " + filename);
        }
        Set<String> foundFiles = new HashSet<>();
        long count = 0;
        try (ZipInputStream zip = new ZipInputStream(archive, StandardCharsets.UTF_8)) {
            ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                if (entry.isDirectory()) continue;
                String entryName = entry.getName().substring(entry.getName().lastIndexOf('/') + 1)
                        .toLowerCase(Locale.ROOT);
                if (EXPECTED_FILES.contains(entryName)) foundFiles.add(entryName);
                if (filename.equals(entryName)) {
                    count = parseCsv(zip, consumer);
                }
                zip.closeEntry();
            }
        } catch (IOException exception) {
            throw new IllegalArgumentException("Unable to stream CVM catalogue ZIP", exception);
        }
        for (String expected : EXPECTED_FILES) {
            if (!foundFiles.contains(expected)) {
                throw new IllegalArgumentException("CVM catalogue archive is missing " + expected);
            }
        }
        if (!foundFiles.contains(filename)) {
            throw new IllegalArgumentException("CVM catalogue archive is missing " + filename);
        }
        return count;
    }

    private long parseCsv(InputStream input, Consumer<Map<String, String>> consumer) throws IOException {
        BufferedReader reader = new BufferedReader(new InputStreamReader(input, StandardCharsets.ISO_8859_1));
        String headerRecord = readRecord(reader);
        if (headerRecord == null) throw new IllegalArgumentException("CVM CSV has no header");
        List<String> header = fields(headerRecord);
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

    private String readRecord(BufferedReader reader) throws IOException {
        String first = reader.readLine();
        if (first == null) return null;
        StringBuilder record = new StringBuilder(first);
        boolean quoted = quoteState(first, false);
        while (quoted) {
            String next = reader.readLine();
            if (next == null) {
                String preview = record.substring(0, Math.min(record.length(), 240)).replace("\\n", " ");
                throw new IllegalArgumentException("Unclosed quoted field in CVM CSV record: " + preview);
            }
            record.append('\n').append(next);
            quoted = quoteState(next, quoted);
        }
        return record.toString();
    }

    private boolean quoteState(String line, boolean quoted) {
        boolean fieldStart = !quoted;
        for (int i = 0; i < line.length(); i++) {
            char ch = line.charAt(i);
            if (quoted) {
                if (ch == '"') {
                    if (i + 1 < line.length() && line.charAt(i + 1) == '"') i++;
                    else quoted = false;
                }
            } else if (ch == ';') {
                fieldStart = true;
            } else if (ch == '"' && fieldStart) {
                quoted = true;
                fieldStart = false;
            } else if (!Character.isWhitespace(ch)) {
                fieldStart = false;
            }
        }
        return quoted;
    }

    private List<String> fields(String line) {
        List<String> result = new ArrayList<>();
        StringBuilder field = new StringBuilder();
        boolean quoted = false;
        boolean fieldStart = true;
        for (int i = 0; i < line.length(); i++) {
            char ch = line.charAt(i);
            if (quoted) {
                if (ch == '"') {
                    if (i + 1 < line.length() && line.charAt(i + 1) == '"') {
                        field.append('"');
                        i++;
                    } else {
                        quoted = false;
                    }
                } else {
                    field.append(ch);
                }
            } else if (ch == ';') {
                result.add(field.toString().trim());
                field.setLength(0);
                fieldStart = true;
            } else if (ch == '"' && fieldStart) {
                quoted = true;
                fieldStart = false;
            } else {
                field.append(ch);
                if (!Character.isWhitespace(ch)) fieldStart = false;
            }
        }
        if (quoted) throw new IllegalArgumentException("Unclosed quoted field in CVM CSV");
        result.add(field.toString().trim());
        if (!result.isEmpty()) result.set(0, result.get(0).replace("\uFEFF", ""));
        return result;
    }
}
