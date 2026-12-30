package com.bracco.ledgerflow.marketdata.provider.cvm;

import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.math.BigDecimal;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import org.springframework.stereotype.Component;

/** Reads the latest competence date from the official CVM daily fund ZIP. */
@Component
public class CvmDailyZipParser {

    private static final DateTimeFormatter BRAZILIAN_DATE = DateTimeFormatter.ofPattern("dd/MM/uuuu");

    public List<CvmDailyFundQuote> parseLatestDay(byte[] zipBytes) {
        if (zipBytes == null || zipBytes.length == 0) {
            throw new IllegalArgumentException("CVM Informe Diário ZIP is empty");
        }
        LocalDate latest = readCsv(zipBytes, StandardCharsets.UTF_8, null, false);
        if (latest == null) {
            latest = readCsv(zipBytes, StandardCharsets.ISO_8859_1, null, false);
        }
        if (latest == null) {
            throw new IllegalArgumentException("CVM Informe Diário ZIP contains no valid daily observations");
        }
        try {
            return readQuotes(zipBytes, StandardCharsets.UTF_8, latest);
        } catch (RuntimeException exception) {
            return readQuotes(zipBytes, StandardCharsets.ISO_8859_1, latest);
        }
    }

    /** Parses every daily observation contained in the monthly ZIP. */
    public List<CvmDailyFundQuote> parseAllDays(byte[] zipBytes) {
        if (zipBytes == null || zipBytes.length == 0) {
            throw new IllegalArgumentException("CVM Informe Diário ZIP is empty");
        }
        try {
            return readQuotes(zipBytes, StandardCharsets.UTF_8, null);
        } catch (RuntimeException exception) {
            return readQuotes(zipBytes, StandardCharsets.ISO_8859_1, null);
        }
    }

    private LocalDate readCsv(byte[] bytes, Charset charset, LocalDate filter, boolean collect) {
        LocalDate latest = null;
        try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(bytes))) {
            ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                if (!entry.isDirectory() && entry.getName().toLowerCase(Locale.ROOT).endsWith(".csv")) {
                    try (BufferedReader reader = new BufferedReader(new InputStreamReader(zip, charset))) {
                        String headerLine = reader.readLine();
                        if (headerLine == null) return null;
                        Map<String, Integer> columns = columns(split(headerLine));
                        String line;
                        while ((line = reader.readLine()) != null) {
                            if (line.isBlank()) continue;
                            List<String> values = split(line);
                            String rawDate = value(values, columns, "DT_COMPTC");
                            LocalDate date = parseDate(rawDate);
                            if (latest == null || date.isAfter(latest)) latest = date;
                        }
                        return latest;
                    }
                }
            }
        } catch (IOException exception) {
            throw new IllegalArgumentException("Unable to read CVM ZIP", exception);
        }
        return latest;
    }

    private List<CvmDailyFundQuote> readQuotes(byte[] bytes, Charset charset, LocalDate latest) {
        List<CvmDailyFundQuote> quotes = new ArrayList<>();
        try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(bytes))) {
            ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                if (!entry.isDirectory() && entry.getName().toLowerCase(Locale.ROOT).endsWith(".csv")) {
                    try (BufferedReader reader = new BufferedReader(new InputStreamReader(zip, charset))) {
                        String headerLine = reader.readLine();
                        if (headerLine == null) throw new IllegalArgumentException("CVM CSV has no header");
                        Map<String, Integer> columns = columns(split(headerLine));
                        String line;
                        while ((line = reader.readLine()) != null) {
                            if (line.isBlank()) continue;
                            List<String> values = split(line);
                            LocalDate referenceDate = parseDate(value(values, columns, "DT_COMPTC"));
                            if (latest != null && !latest.equals(referenceDate)) continue;
                            String classCnpj = columns.containsKey("CNPJ_FUNDO_CLASSE")
                                    ? normalizeCnpj(value(values, columns, "CNPJ_FUNDO_CLASSE")) : "";
                            String fundCnpj = columns.containsKey("CNPJ_FUNDO")
                                    ? normalizeCnpj(value(values, columns, "CNPJ_FUNDO")) : "";
                            boolean classLevel = !classCnpj.isBlank();
                            String cnpj = classLevel ? classCnpj : fundCnpj;
                            if (cnpj.isBlank()) continue;
                            String subclass = columns.containsKey("ID_SUBCLASSE")
                                    ? normalizeIdentifier(value(values, columns, "ID_SUBCLASSE")) : "";
                            BigDecimal nav = decimal(value(values, columns, "VL_QUOTA"));
                            BigDecimal netAssets = optionalDecimal(values, columns, "VL_PATRIM_LIQ");
                            BigDecimal subscriptions = optionalDecimal(values, columns, "CAPTC_DIA");
                            BigDecimal redemptions = optionalDecimal(values, columns, "RESG_DIA");
                            Long shareholders = optionalLong(values, columns, "NR_COTST");
                            if (nav == null || nav.signum() <= 0) continue;
                            quotes.add(new CvmDailyFundQuote(cnpj, fundCnpj, subclass, referenceDate,
                                    nav, netAssets, subscriptions, redemptions, shareholders, classLevel));
                        }
                        return List.copyOf(quotes);
                    }
                }
            }
        } catch (IOException exception) {
            throw new IllegalArgumentException("Unable to parse CVM daily ZIP", exception);
        }
        throw new IllegalArgumentException("CVM ZIP does not contain a CSV file");
    }

    private Map<String, Integer> columns(List<String> header) {
        Map<String, Integer> result = new HashMap<>();
        for (int i = 0; i < header.size(); i++) result.put(header.get(i).replace("\uFEFF", "").trim(), i);
        if (!result.containsKey("CNPJ_FUNDO_CLASSE") && !result.containsKey("CNPJ_FUNDO")) {
            throw new IllegalArgumentException("CVM CSV missing CNPJ_FUNDO_CLASSE/CNPJ_FUNDO");
        }
        for (String required : List.of("DT_COMPTC", "VL_QUOTA")) {
            if (!result.containsKey(required)) throw new IllegalArgumentException("CVM CSV missing " + required);
        }
        return result;
    }

    private String value(List<String> values, Map<String, Integer> columns, String name) {
        return values.get(columns.get(name)).trim();
    }

    private LocalDate parseDate(String value) {
        try {
            return value.contains("/") ? LocalDate.parse(value, BRAZILIAN_DATE) : LocalDate.parse(value);
        } catch (DateTimeParseException exception) {
            throw new IllegalArgumentException("Invalid CVM competence date: " + value, exception);
        }
    }

    private BigDecimal decimal(String value) {
        if (value == null || value.isBlank()) return null;
        String normalized = value.trim();
        if (normalized.contains(",")) normalized = normalized.replace(".", "").replace(",", ".");
        return new BigDecimal(normalized);
    }

    private BigDecimal optionalDecimal(List<String> values, Map<String, Integer> columns, String name) {
        return columns.containsKey(name) ? decimal(value(values, columns, name)) : null;
    }

    private Long optionalLong(List<String> values, Map<String, Integer> columns, String name) {
        if (!columns.containsKey(name)) return null;
        String raw = value(values, columns, name);
        if (raw == null || raw.isBlank()) return null;
        try { return Long.parseLong(raw.trim()); }
        catch (NumberFormatException exception) { return null; }
    }

    private String normalizeCnpj(String value) {
        return value == null ? "" : value.replaceAll("\\D", "");
    }

    private String normalizeIdentifier(String value) {
        return value == null ? "" : value.trim().toUpperCase(Locale.ROOT);
    }

    private List<String> split(String line) {
        List<String> values = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        boolean quoted = false;
        for (int i = 0; i < line.length(); i++) {
            char ch = line.charAt(i);
            if (ch == '"') {
                if (quoted && i + 1 < line.length() && line.charAt(i + 1) == '"') {
                    current.append('"'); i++;
                } else quoted = !quoted;
            } else if (ch == ';' && !quoted) {
                values.add(current.toString()); current.setLength(0);
            } else current.append(ch);
        }
        if (quoted) throw new IllegalArgumentException("Unclosed quoted field in CVM CSV");
        values.add(current.toString());
        return values;
    }
}
