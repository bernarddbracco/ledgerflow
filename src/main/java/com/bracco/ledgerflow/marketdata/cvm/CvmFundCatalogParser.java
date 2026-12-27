package com.bracco.ledgerflow.marketdata.cvm;

import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.zip.ZipInputStream;
import org.springframework.stereotype.Component;

/** Reads active fund classes from the CVM registration archive. */
@Component
public class CvmFundCatalogParser {

    public List<FundClass> parse(byte[] archive) {
        if (archive == null || archive.length == 0) {
            throw new IllegalArgumentException("CVM catalog archive is empty");
        }
        try (var zip = new ZipInputStream(new ByteArrayInputStream(archive))) {
            Map<String, String> classCnpjs = new LinkedHashMap<>();
            Map<String, FundClass> result = new LinkedHashMap<>();
            List<Subclass> subclasses = new ArrayList<>();
            boolean foundClasses = false;
            java.util.zip.ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                var reader = new BufferedReader(new InputStreamReader(zip, StandardCharsets.ISO_8859_1));
                if (entry.getName().equalsIgnoreCase("registro_classe.csv")) {
                    readClasses(reader, classCnpjs, result);
                    foundClasses = true;
                } else if (entry.getName().equalsIgnoreCase("registro_subclasse.csv")) {
                    subclasses.addAll(readSubclasses(reader));
                }
            }
            if (!foundClasses) throw new IllegalArgumentException("CVM catalog archive lacks registro_classe.csv");
            for (Subclass subclass : subclasses) {
                String cnpj = classCnpjs.get(subclass.parentId());
                if (cnpj == null) continue;
                add(result, new FundClass("CVM-" + cnpj + "-" + subclass.id(), subclass.name()));
            }
            return List.copyOf(result.values());
        } catch (IOException exception) {
            throw new IllegalArgumentException("Unable to read CVM catalog archive", exception);
        }
    }

    private void readClasses(BufferedReader reader, Map<String, String> classCnpjs,
            Map<String, FundClass> result) throws IOException {
        Map<String, Integer> columns = columns(reader, List.of("CNPJ_Classe", "Denominacao_Social", "Situacao"));
        for (String line; (line = readRecord(reader)) != null;) {
            if (line.isBlank()) continue;
            List<String> row = fields(line);
            if (row.size() != columns.size()) throw new IllegalArgumentException("Invalid CVM catalog column count");
            if (!value(row, columns, "Situacao").equalsIgnoreCase("Em Funcionamento Normal")) continue;
            String cnpj = value(row, columns, "CNPJ_Classe").replaceAll("[./-]", "").toUpperCase(Locale.ROOT);
            String name = value(row, columns, "Denominacao_Social");
            if (!cnpj.matches("[A-Z0-9]{14}") || name.isBlank()) continue;
            if (columns.containsKey("ID_Registro_Classe")) {
                classCnpjs.put(value(row, columns, "ID_Registro_Classe"), cnpj);
            }
            add(result, new FundClass("CVM-" + cnpj, name));
        }
    }

    private List<Subclass> readSubclasses(BufferedReader reader) throws IOException {
        Map<String, Integer> columns = columns(reader,
                List.of("ID_Registro_Classe", "ID_Subclasse", "Denominacao_Social", "Situacao"));
        List<Subclass> result = new ArrayList<>();
        for (String line; (line = readRecord(reader)) != null;) {
            if (line.isBlank()) continue;
            List<String> row = fields(line);
            if (row.size() != columns.size()) throw new IllegalArgumentException("Invalid CVM subclass column count");
            String id = value(row, columns, "ID_Subclasse").toUpperCase(Locale.ROOT);
            String name = value(row, columns, "Denominacao_Social");
            if (value(row, columns, "Situacao").equalsIgnoreCase("Em Funcionamento Normal")
                    && id.matches("[A-Z0-9]{1,20}") && !name.isBlank()) {
                result.add(new Subclass(value(row, columns, "ID_Registro_Classe"), id, name));
            }
        }
        return result;
    }

    private Map<String, Integer> columns(BufferedReader reader, List<String> required) throws IOException {
        String first = readRecord(reader);
        if (first == null) throw new IllegalArgumentException("CVM catalog has no header");
        List<String> header = fields(first);
        Map<String, Integer> columns = new LinkedHashMap<>();
        for (int i = 0; i < header.size(); i++) {
            columns.put(header.get(i).replace("\uFEFF", "").trim(), i);
        }
        for (String name : required) {
            if (!columns.containsKey(name)) {
                throw new IllegalArgumentException("Missing CVM catalog column: " + name);
            }
        }
        return columns;
    }

    private String value(List<String> row, Map<String, Integer> columns, String column) {
        return row.get(columns.get(column)).trim();
    }

    private void add(Map<String, FundClass> result, FundClass candidate) {
        FundClass previous = result.putIfAbsent(candidate.code(), candidate);
        if (previous != null && !previous.equals(candidate)) {
            throw new IllegalArgumentException("Conflicting CVM class records for " + candidate.code());
        }
    }

    private String readRecord(BufferedReader reader) throws IOException {
        String line = reader.readLine();
        if (line == null) return null;
        var record = new StringBuilder(line);
        boolean quoted = false;
        boolean fieldStart = true;
        for (int i = 0; i < record.length(); i++) {
            char ch = record.charAt(i);
            if (quoted && ch == '"') {
                if (i + 1 < record.length() && record.charAt(i + 1) == '"') i++;
                else quoted = false;
            } else if (!quoted && fieldStart && ch == '"') {
                quoted = true;
                fieldStart = false;
            } else if (!quoted && ch == ';') {
                fieldStart = true;
            } else {
                fieldStart = false;
            }
            if (i == record.length() - 1 && quoted) {
                line = reader.readLine();
                if (line == null) throw new IllegalArgumentException("Unclosed CVM catalog field");
                record.append('\n').append(line);
            }
        }
        return record.toString();
    }

    private List<String> fields(String line) {
        List<String> result = new ArrayList<>();
        var field = new StringBuilder();
        boolean quoted = false;
        for (int i = 0; i < line.length(); i++) {
            char ch = line.charAt(i);
            if (ch == '"' && (quoted || field.isEmpty())) {
                if (quoted && i + 1 < line.length() && line.charAt(i + 1) == '"') {
                    field.append('"');
                    i++;
                } else quoted = !quoted;
            } else if (ch == ';' && !quoted) {
                result.add(field.toString());
                field.setLength(0);
            } else field.append(ch);
        }
        if (quoted) throw new IllegalArgumentException("Unclosed CVM catalog field");
        result.add(field.toString());
        return result;
    }

    public record FundClass(String code, String name) {}
    private record Subclass(String parentId, String id, String name) {}
}
