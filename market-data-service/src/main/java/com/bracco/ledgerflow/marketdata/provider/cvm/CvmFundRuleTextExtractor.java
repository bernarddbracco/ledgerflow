package com.bracco.ledgerflow.marketdata.provider.cvm;

import java.math.BigDecimal;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

/** Deterministic Portuguese CVM-document rule extraction. No model or external AI service is used. */
@Component
public class CvmFundRuleTextExtractor {

    private static final Pattern DURATION = Pattern.compile(
            "(?i)\\bD\\s*\\+\\s*(\\d{1,3})\\s*(?:dias?\\s*)?(uteis|úteis|corridos)?\\b"
                    + "|\\b(\\d{1,3})\\s*dias?\\s*(uteis|úteis|corridos)\\b");
    private static final List<RuleAnchor> DEADLINE_ANCHORS = List.of(
            new RuleAnchor("applicationSettlement", Pattern.compile(
                    "(?i)(?:liquida[cç][aã]o|pagamento)[^.;]{0,100}aplica[cç][aã]o")),
            new RuleAnchor("redemptionQuotation", Pattern.compile(
                    "(?i)(?:c[oó]tiza[cç][aã]o|convers[aã]o)[^.;]{0,120}resgate|resgate[^.;]{0,120}(?:c[oó]tiza[cç][aã]o|convers[aã]o)")),
            new RuleAnchor("redemptionSettlement", Pattern.compile(
                    "(?i)(?:pagamento|liquida[cç][aã]o)[^.;]{0,100}resgate")),
            new RuleAnchor("applicationQuotation", Pattern.compile(
                    "(?i)(?:c[oó]tiza[cç][aã]o|convers[aã]o)[^.;]{0,120}aplica[cç][aã]o"))
    );
    private static final List<NumericAnchor> NUMERIC_ANCHORS = List.of(
            new NumericAnchor("administrationFee", Pattern.compile(
                    "(?i)taxa\\s+de\\s+administra[cç][aã]o[^0-9%]{0,100}(\\d{1,3}(?:[,.]\\d{1,4})?)\\s*%")),
            new NumericAnchor("managementFee", Pattern.compile(
                    "(?i)taxa\\s+de\\s+gest[aã]o[^0-9%]{0,100}(\\d{1,3}(?:[,.]\\d{1,4})?)\\s*%")),
            new NumericAnchor("performanceFee", Pattern.compile(
                    "(?i)taxa\\s+de\\s+performance[^0-9%]{0,100}(\\d{1,3}(?:[,.]\\d{1,4})?)\\s*%")),
            new NumericAnchor("entryFee", Pattern.compile(
                    "(?i)taxa\\s+de\\s+entrada[^0-9%]{0,100}(\\d{1,3}(?:[,.]\\d{1,4})?)\\s*%")),
            new NumericAnchor("exitFee", Pattern.compile(
                    "(?i)taxa\\s+de\\s+sa[ií]da[^0-9%]{0,100}(\\d{1,3}(?:[,.]\\d{1,4})?)\\s*%")),
            new NumericAnchor("minimumApplication", Pattern.compile(
                    "(?i)(?:aplica[cç][aã]o|investimento)\\s+m[ií]nim[oa][^R$]{0,100}R?\\$?\\s*(\\d[\\d.]*[,]?\\d{0,2})")),
            new NumericAnchor("minimumBalance", Pattern.compile(
                    "(?i)saldo\\s+m[ií]nim[oa][^R$]{0,100}R?\\$?\\s*(\\d[\\d.]*[,]?\\d{0,2})")),
            new NumericAnchor("minimumMovement", Pattern.compile(
                    "(?i)(?:movimenta[cç][aã]o|resgate)\\s+m[ií]nim[oa][^R$]{0,100}R?\\$?\\s*(\\d[\\d.]*[,]?\\d{0,2})"))
    );
    private static final List<TextAnchor> TEXT_ANCHORS = List.of(
            new TextAnchor("investmentPolicy", Pattern.compile("(?i)pol[ií]tica\\s+de\\s+investimento")),
            new TextAnchor("targetAudience", Pattern.compile("(?i)p[uú]blico[- ]alvo")),
            new TextAnchor("taxTreatment", Pattern.compile("(?i)(?:tributa[cç][aã]o|tratamento\\s+tribut[aá]rio)")),
            new TextAnchor("benchmark", Pattern.compile("(?i)(?:benchmark|[ií]ndice\\s+de\\s+refer[eê]ncia)"))
    );

    public List<ExtractedFundRule> extract(String documentText) {
        if (documentText == null || documentText.isBlank()) return List.of();
        String text = documentText.replace('\u00a0', ' ').replaceAll("[\\t ]+", " ");
        List<ExtractedFundRule> result = new ArrayList<>();
        extractDeadlines(text, result);
        extractNumeric(text, result);
        extractText(text, result);
        return List.copyOf(result);
    }

    private void extractDeadlines(String text, List<ExtractedFundRule> result) {
        for (RuleAnchor anchor : DEADLINE_ANCHORS) {
            Matcher matcher = anchor.pattern().matcher(text);
            while (matcher.find()) {
                String evidence = sentenceWindow(text, matcher.start(), matcher.end());
                Matcher duration = DURATION.matcher(evidence);
                if (!duration.find()) continue;
                String number = duration.group(1) != null ? duration.group(1) : duration.group(3);
                String dayKind = duration.group(2) != null ? duration.group(2) : duration.group(4);
                if (dayKind == null) {
                    String normalized = normalize(evidence);
                    if (normalized.contains("dias uteis") || normalized.contains("dia util")) dayKind = "uteis";
                    else if (normalized.contains("dias corridos") || normalized.contains("dia corrido")) dayKind = "corridos";
                    else continue;
                }
                String unit = normalize(dayKind).startsWith("ute") ? "BUSINESS_DAYS" : "CALENDAR_DAYS";
                result.add(new ExtractedFundRule(anchor.ruleCode(), new BigDecimal(number), null, unit,
                        evidence, new BigDecimal("0.85")));
                break;
            }
        }
    }

    private void extractNumeric(String text, List<ExtractedFundRule> result) {
        for (NumericAnchor anchor : NUMERIC_ANCHORS) {
            Matcher matcher = anchor.pattern().matcher(text);
            if (!matcher.find()) continue;
            String raw = matcher.group(1);
            if (raw.contains(",")) raw = raw.replace(".", "").replace(",", ".");
            try {
                String unit = anchor.ruleCode().endsWith("Fee") ? "PERCENTAGE" : "AMOUNT";
                String evidence = window(text, matcher.start(), matcher.end(), 100, 100);
                result.add(new ExtractedFundRule(anchor.ruleCode(), new BigDecimal(raw), null,
                        unit, evidence, new BigDecimal("0.75")));
            } catch (NumberFormatException ignored) {
                // Ambiguous monetary formats are not guessed.
            }
        }
    }

    private void extractText(String text, List<ExtractedFundRule> result) {
        for (TextAnchor anchor : TEXT_ANCHORS) {
            Matcher matcher = anchor.pattern().matcher(text);
            if (!matcher.find()) continue;
            int start = matcher.end();
            while (start < text.length() && (text.charAt(start) == ':' || text.charAt(start) == '-' || text.charAt(start) == ' ')) start++;
            int end = text.indexOf('\n', start);
            if (end < 0) end = Math.min(text.length(), start + 300);
            else end = Math.min(end, start + 300);
            String value = text.substring(start, end).replaceAll("\\s+", " ").trim();
            if (value.length() < 3) continue;
            result.add(new ExtractedFundRule(anchor.ruleCode(), null, value, "TEXT",
                    window(text, matcher.start(), end, 0, 0), new BigDecimal("0.60")));
        }
    }

    private String sentenceWindow(String text, int start, int end) {
        int from = start;
        while (from > 0 && text.charAt(from - 1) != '.' && text.charAt(from - 1) != ';'
                && text.charAt(from - 1) != '\\n') from--;
        int to = end;
        while (to < text.length() && text.charAt(to) != '.' && text.charAt(to) != ';'
                && text.charAt(to) != '\\n') to++;
        if (to < text.length()) to++;
        return text.substring(from, to).replaceAll("\\\\s+", " ").trim();
    }

    private String window(String text, int start, int end, int before, int after) {
        int from = Math.max(0, start - before);
        int to = Math.min(text.length(), end + after);
        String evidence = text.substring(from, to).replaceAll("\\s+", " ").trim();
        return evidence.length() > 4000 ? evidence.substring(0, 4000) : evidence;
    }

    private String normalize(String value) {
        return Normalizer.normalize(value, Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT);
    }

    private record RuleAnchor(String ruleCode, Pattern pattern) {}
    private record NumericAnchor(String ruleCode, Pattern pattern) {}
    private record TextAnchor(String ruleCode, Pattern pattern) {}

    public record ExtractedFundRule(String ruleCode, BigDecimal valueNumeric, String valueText,
            String unit, String evidenceText, BigDecimal confidence) {}
}
