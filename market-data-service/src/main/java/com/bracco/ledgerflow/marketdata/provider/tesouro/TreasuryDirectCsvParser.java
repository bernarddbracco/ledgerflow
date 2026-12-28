package com.bracco.ledgerflow.marketdata.provider.tesouro;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.springframework.stereotype.Component;

/**
 * Parser for the official Tesouro Transparente daily CSV.
 * The file uses semicolon separators, Brazilian decimal notation and DD/MM/YYYY dates.
 */
@Component
public class TreasuryDirectCsvParser {

    private static final DateTimeFormatter DATE_FORMAT = DateTimeFormatter.ofPattern("dd/MM/uuuu");

    public List<TreasuryDirectQuote> parseLatestQuotes(String csv) {
        if (csv == null || csv.isBlank()) {
            throw new IllegalArgumentException("Tesouro Direto CSV is empty");
        }

        String[] lines = csv.split("\\R");
        if (lines.length < 2) {
            throw new IllegalArgumentException("Tesouro Direto CSV does not contain data rows");
        }

        List<String> header = splitLine(lines[0]);
        Map<String, Integer> columns = indexColumns(header);
        List<TreasuryDirectQuote> quotes = new ArrayList<>();
        LocalDate latestReferenceDate = null;

        for (int lineNumber = 1; lineNumber < lines.length; lineNumber++) {
            String line = lines[lineNumber];
            if (line == null || line.isBlank()) {
                continue;
            }
            List<String> values = splitLine(line);
            if (values.size() != header.size()) {
                throw new IllegalArgumentException("Invalid Tesouro Direto CSV column count at line " + (lineNumber + 1));
            }

            String title = value(values, columns, "Tipo Titulo");
            if (title.isBlank()) {
                continue;
            }
            LocalDate maturityDate = parseDate(value(values, columns, "Data Vencimento"), lineNumber);
            LocalDate referenceDate = parseDate(value(values, columns, "Data Base"), lineNumber);
            TreasuryDirectQuote quote = new TreasuryDirectQuote(
                    title,
                    maturityDate,
                    referenceDate,
                    parseDecimal(value(values, columns, "Taxa Compra Manha")),
                    parseDecimal(value(values, columns, "Taxa Venda Manha")),
                    parseDecimal(value(values, columns, "PU Compra Manha")),
                    parseDecimal(value(values, columns, "PU Venda Manha")),
                    parseDecimal(value(values, columns, "PU Base Manha"))
            );
            quotes.add(quote);
            if (latestReferenceDate == null || referenceDate.isAfter(latestReferenceDate)) {
                latestReferenceDate = referenceDate;
            }
        }

        if (latestReferenceDate == null) {
            throw new IllegalArgumentException("Tesouro Direto CSV contains no valid reference dates");
        }

        LocalDate latest = latestReferenceDate;
        return quotes.stream().filter(quote -> quote.referenceDate().equals(latest)).toList();
    }

    private Map<String, Integer> indexColumns(List<String> header) {
        Map<String, Integer> columns = new HashMap<>();
        for (int index = 0; index < header.size(); index++) {
            columns.put(header.get(index).replace("\uFEFF", "").trim(), index);
        }
        for (String required : List.of(
                "Tipo Titulo", "Data Vencimento", "Data Base",
                "Taxa Compra Manha", "Taxa Venda Manha",
                "PU Compra Manha", "PU Venda Manha", "PU Base Manha")) {
            if (!columns.containsKey(required)) {
                throw new IllegalArgumentException("Missing required Tesouro Direto CSV column: " + required);
            }
        }
        return columns;
    }

    private String value(List<String> values, Map<String, Integer> columns, String column) {
        return values.get(columns.get(column)).trim();
    }

    private LocalDate parseDate(String value, int lineNumber) {
        try {
            return LocalDate.parse(value, DATE_FORMAT);
        } catch (DateTimeParseException exception) {
            throw new IllegalArgumentException("Invalid Tesouro Direto date at line " + (lineNumber + 1), exception);
        }
    }

    private BigDecimal parseDecimal(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String normalized = value.trim().replace(".", "").replace(",", ".");
        try {
            return new BigDecimal(normalized);
        } catch (NumberFormatException exception) {
            throw new IllegalArgumentException("Invalid Brazilian decimal value: " + value, exception);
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
            throw new IllegalArgumentException("Unclosed quoted field in Tesouro Direto CSV");
        }
        values.add(value.toString());
        return values;
    }
}
