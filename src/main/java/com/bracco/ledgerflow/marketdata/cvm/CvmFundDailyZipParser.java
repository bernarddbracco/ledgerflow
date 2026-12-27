package com.bracco.ledgerflow.marketdata.cvm;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import org.springframework.stereotype.Component;

/**
 * Reads the CVM monthly Informe Diário ZIP and extracts NAV observations only
 * for fund instruments already registered in LedgerFlow.
 */
@Component
public class CvmFundDailyZipParser {

    private static final DateTimeFormatter BRAZILIAN_DATE = DateTimeFormatter.ofPattern("dd/MM/uuuu");

    public List<CvmFundDailyQuote> parse(byte[] zipBytes, Set<String> registeredInstrumentCodes) {
        if (zipBytes == null || zipBytes.length == 0) {
            throw new IllegalArgumentException("CVM Informe Diário ZIP is empty");
        }
        if (registeredInstrumentCodes == null || registeredInstrumentCodes.isEmpty()) {
            return List.of();
        }

        String csv = extractCsv(zipBytes);
        String[] lines = csv.split("\\R");
        if (lines.length < 2) {
            throw new IllegalArgumentException("CVM Informe Diário CSV contains no data rows");
        }

        List<String> header = splitLine(lines[0]);
        Map<String, Integer> columns = indexColumns(header);
        Set<String> normalizedCodes = new HashSet<>();
        registeredInstrumentCodes.forEach(code -> normalizedCodes.add(code.toLowerCase(Locale.ROOT)));

        Map<String, CvmFundDailyQuote> quotesByKey = new HashMap<>();
        for (int lineNumber = 1; lineNumber < lines.length; lineNumber++) {
            String line = lines[lineNumber];
            if (line == null || line.isBlank()) {
                continue;
            }
            List<String> values = splitLine(line);
            if (values.size() != header.size()) {
                throw new IllegalArgumentException("Invalid CVM CSV column count at line " + (lineNumber + 1));
            }

            String cnpj = normalizeIdentifier(value(values, columns, columns.containsKey("CNPJ_FUNDO_CLASSE")
                    ? "CNPJ_FUNDO_CLASSE" : "CNPJ_FUNDO"));
            if (cnpj.isBlank()) {
                continue;
            }
            String subclassId = columns.containsKey("ID_SUBCLASSE")
                    ? normalizeIdentifier(value(values, columns, "ID_SUBCLASSE")) : "";
            String instrumentCode = "CVM-" + cnpj + (subclassId.isBlank() ? "" : "-" + subclassId);
            if (!normalizedCodes.contains(instrumentCode.toLowerCase(Locale.ROOT))) {
                continue;
            }

            LocalDate referenceDate = parseDate(value(values, columns, "DT_COMPTC"), lineNumber);
            BigDecimal nav = parseDecimal(value(values, columns, "VL_QUOTA"), lineNumber);
            if (nav == null || nav.signum() <= 0) {
                continue;
            }
            CvmFundDailyQuote quote = new CvmFundDailyQuote(instrumentCode, referenceDate, nav);
            quotesByKey.put(instrumentCode + "|" + referenceDate, quote);
        }
        return List.copyOf(quotesByKey.values());
    }

    private String extractCsv(byte[] zipBytes) {
        try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(zipBytes))) {
            ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                if (!entry.isDirectory() && entry.getName().toLowerCase(Locale.ROOT).endsWith(".csv")) {
                    ByteArrayOutputStream output = new ByteArrayOutputStream();
                    zip.transferTo(output);
                    byte[] bytes = output.toByteArray();
                    String utf8 = new String(bytes, StandardCharsets.UTF_8);
                    return utf8.indexOf('\uFFFD') >= 0
                            ? new String(bytes, StandardCharsets.ISO_8859_1) : utf8;
                }
            }
        } catch (IOException exception) {
            throw new IllegalArgumentException("Unable to read CVM Informe Diário ZIP", exception);
        }
        throw new IllegalArgumentException("CVM Informe Diário ZIP does not contain a CSV file");
    }

    private Map<String, Integer> indexColumns(List<String> header) {
        Map<String, Integer> columns = new HashMap<>();
        for (int index = 0; index < header.size(); index++) {
            columns.put(header.get(index).replace("\uFEFF", "").trim(), index);
        }
        if (!columns.containsKey("CNPJ_FUNDO_CLASSE") && !columns.containsKey("CNPJ_FUNDO")) {
            throw new IllegalArgumentException("CVM CSV is missing CNPJ_FUNDO_CLASSE/CNPJ_FUNDO");
        }
        for (String required : List.of("DT_COMPTC", "VL_QUOTA")) {
            if (!columns.containsKey(required)) {
                throw new IllegalArgumentException("CVM CSV is missing required column: " + required);
            }
        }
        return columns;
    }

    private String normalizeIdentifier(String value) {
        if (value == null) return "";
        return value.replaceAll("[^A-Za-z0-9]", "").toUpperCase(Locale.ROOT);
    }

    private String value(List<String> values, Map<String, Integer> columns, String column) {
        return values.get(columns.get(column)).trim();
    }

    private LocalDate parseDate(String value, int lineNumber) {
        try {
            return value.contains("/")
                    ? LocalDate.parse(value, BRAZILIAN_DATE)
                    : LocalDate.parse(value);
        } catch (DateTimeParseException exception) {
            throw new IllegalArgumentException("Invalid CVM competence date at line " + (lineNumber + 1), exception);
        }
    }

    private BigDecimal parseDecimal(String value, int lineNumber) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String normalized = value.trim();
        if (normalized.contains(",") && !normalized.contains(".")) {
            normalized = normalized.replace(",", ".");
        }
        try {
            return new BigDecimal(normalized);
        } catch (NumberFormatException exception) {
            throw new IllegalArgumentException("Invalid CVM NAV at line " + (lineNumber + 1), exception);
        }
    }

    private List<String> splitLine(String line) {
        List<String> values = new ArrayList<>();
        StringBuilder value = new StringBuilder();
        boolean quoted = false;
        for (int index = 0; index < line.length(); index++) {
            char current = line.charAt(index);
            if (current == '"') {
                if (quoted && index + 1 < line.length() && line.charAt(index + 1) == '"') {
                    value.append('"');
                    index++;
                } else {
                    quoted = !quoted;
                }
            } else if (current == ';' && !quoted) {
                values.add(value.toString());
                value.setLength(0);
            } else {
                value.append(current);
            }
        }
        if (quoted) {
            throw new IllegalArgumentException("Unclosed quoted field in CVM CSV");
        }
        values.add(value.toString());
        return values;
    }
}
