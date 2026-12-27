package com.bracco.ledgerflow.marketdata.cvm;

import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.math.BigDecimal;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.CodingErrorAction;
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
 * for fund instruments already registered in LedgerFlow. CSV rows are streamed
 * to avoid retaining the full monthly file in memory.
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

        Set<String> normalizedCodes = new HashSet<>();
        registeredInstrumentCodes.forEach(code -> normalizedCodes.add(code.toLowerCase(Locale.ROOT)));
        try {
            return parseZip(zipBytes, normalizedCodes, StandardCharsets.UTF_8);
        } catch (CharacterCodingException exception) {
            try {
                return parseZip(zipBytes, normalizedCodes, StandardCharsets.ISO_8859_1);
            } catch (IOException fallbackException) {
                throw new IllegalArgumentException("Unable to read CVM Informe Diário ZIP", fallbackException);
            }
        } catch (IOException exception) {
            throw new IllegalArgumentException("Unable to read CVM Informe Diário ZIP", exception);
        }
    }

    private List<CvmFundDailyQuote> parseZip(byte[] zipBytes, Set<String> registeredCodes, Charset charset)
            throws IOException {
        try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(zipBytes))) {
            ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                if (!entry.isDirectory() && entry.getName().toLowerCase(Locale.ROOT).endsWith(".csv")) {
                    try (BufferedReader reader = new BufferedReader(new InputStreamReader(zip, charset.newDecoder()
                            .onMalformedInput(CodingErrorAction.REPORT)
                            .onUnmappableCharacter(CodingErrorAction.REPORT)))) {
                        return parseCsv(reader, registeredCodes);
                    }
                }
            }
        }
        throw new IllegalArgumentException("CVM Informe Diário ZIP does not contain a CSV file");
    }

    private List<CvmFundDailyQuote> parseCsv(BufferedReader reader, Set<String> registeredCodes)
            throws IOException {
        String headerLine = reader.readLine();
        if (headerLine == null || headerLine.isBlank()) {
            throw new IllegalArgumentException("CVM Informe Diário CSV contains no header");
        }
        List<String> header = splitLine(headerLine);
        Map<String, Integer> columns = indexColumns(header);
        Map<String, CvmFundDailyQuote> quotesByKey = new HashMap<>();

        String line;
        int lineNumber = 1;
        while ((line = reader.readLine()) != null) {
            lineNumber++;
            if (line.isBlank()) {
                continue;
            }
            List<String> values = splitLine(line);
            if (values.size() != header.size()) {
                throw new IllegalArgumentException("Invalid CVM CSV column count at line " + lineNumber);
            }

            String cnpjColumn = columns.containsKey("CNPJ_FUNDO_CLASSE")
                    ? "CNPJ_FUNDO_CLASSE" : "CNPJ_FUNDO";
            String cnpj = normalizeIdentifier(value(values, columns, cnpjColumn));
            if (cnpj.isBlank()) {
                continue;
            }
            String subclassId = columns.containsKey("ID_SUBCLASSE")
                    ? normalizeIdentifier(value(values, columns, "ID_SUBCLASSE")) : "";
            String instrumentCode = "CVM-" + cnpj + (subclassId.isBlank() ? "" : "-" + subclassId);
            if (!registeredCodes.contains(instrumentCode.toLowerCase(Locale.ROOT))) {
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
            throw new IllegalArgumentException("Invalid CVM competence date at line " + lineNumber, exception);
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
            throw new IllegalArgumentException("Invalid CVM NAV at line " + lineNumber, exception);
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
