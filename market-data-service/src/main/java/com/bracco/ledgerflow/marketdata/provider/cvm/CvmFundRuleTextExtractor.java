package com.bracco.ledgerflow.marketdata.provider.cvm;

import java.math.BigDecimal;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

/**
 * Deterministic Portuguese CVM-document rule extraction.
 *
 * The extractor deliberately rejects durations without an explicit day basis and keeps
 * the original clause as evidence. It does not infer missing operational terms.
 */
@Component
public class CvmFundRuleTextExtractor {

    private static final Pattern DURATION = Pattern.compile(
            "(?i)\\b(?:D\\s*\\+\\s*)?(\\d{1,3})\\s*(?:dias?\\s*)?(úteis|uteis|corridos)\\b");
    private static final Pattern APPLICATION = Pattern.compile(
            "(?i)\\b(aplica[cç][aã]o|aportes?|subscri[cç][aã]o|investimento)\\b");
    private static final Pattern REDEMPTION = Pattern.compile(
            "(?i)\\b(resgates?|pagamento\\s+de\\s+resgate)\\b");
    private static final Pattern QUOTATION = Pattern.compile(
            "(?i)\\b(c[oó]tiza[cç][aã]o|convers[aã]o(?:\\s+de\\s+cotas?)?)\\b");
    private static final Pattern SETTLEMENT = Pattern.compile(
            "(?i)\\b(pagamento|liquida[cç][aã]o|cr[eé]dito)\\b");
    private static final Pattern GRACE_PERIOD = Pattern.compile(
            "(?i)\\bcar[eê]ncia\\b");
    private static final Pattern CUTOFF_TIME = Pattern.compile(
            "(?i)(?:at[eé]\\s+(?:a|as|às)?\\s*|hor[aá]rio\\s+(?:limite\\s*)?(?:de|:)?\\s*)"
                    + "(\\d{1,2})(?::|h|\\s+horas?)(\\d{2})?\\b");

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
        extractOperationalRules(text, result);
        extractNumeric(text, result);
        extractText(text, result);
        return List.copyOf(result);
    }

    private void extractOperationalRules(String text, List<ExtractedFundRule> result) {
        for (String clause : clauses(text)) {
            Matcher duration = DURATION.matcher(clause);
            while (duration.find()) {
                String dayKind = normalize(duration.group(2));
                String unit = dayKind.startsWith("ute") ? "BUSINESS_DAYS" : "CALENDAR_DAYS";
                String operation = nearestCategory(clause, duration.start(), APPLICATION, REDEMPTION);
                if (operation == null) continue;

                if (GRACE_PERIOD.matcher(clause).find() && "REDEMPTION".equals(operation)) {
                    result.add(new ExtractedFundRule("redemptionGracePeriod",
                            new BigDecimal(duration.group(1)), null, unit, clause.trim(), new BigDecimal("0.85")));
                    continue;
                }

                String stage = nearestCategory(clause, duration.start(), QUOTATION, SETTLEMENT);
                if (stage == null) continue;
                String ruleCode = operation.equals("APPLICATION")
                        ? (stage.equals("QUOTATION") ? "applicationQuotation" : "applicationSettlement")
                        : (stage.equals("QUOTATION") ? "redemptionQuotation" : "redemptionSettlement");
                result.add(new ExtractedFundRule(ruleCode, new BigDecimal(duration.group(1)),
                        null, unit, clause.trim(), new BigDecimal("0.90")));
            }

            Matcher cutoff = CUTOFF_TIME.matcher(clause);
            if (cutoff.find()) {
                String operation = nearestCategory(clause, cutoff.start(), APPLICATION, REDEMPTION);
                if (operation != null) {
                    int hour = Integer.parseInt(cutoff.group(1));
                    int minute = cutoff.group(2) == null ? 0 : Integer.parseInt(cutoff.group(2));
                    if (hour <= 23 && minute <= 59) {
                        String ruleCode = operation.equals("APPLICATION")
                                ? "applicationCutoffTime" : "redemptionCutoffTime";
                        result.add(new ExtractedFundRule(ruleCode, null,
                                "%02d:%02d".formatted(hour, minute), "TEXT",
                                clause.trim(), new BigDecimal("0.80")));
                    }
                }
            }
        }
    }

    private List<String> clauses(String text) {
        return List.of(text.split("(?<=[.;])\\s+|[\\r\\n]+"));
    }

    private String nearestCategory(String text, int position, Pattern first, Pattern second) {
        int firstDistance = nearestDistance(first, text, position);
        int secondDistance = nearestDistance(second, text, position);
        if (firstDistance == Integer.MAX_VALUE && secondDistance == Integer.MAX_VALUE) return null;
        if (firstDistance == secondDistance) return null;
        return firstDistance < secondDistance
                ? (first == APPLICATION ? "APPLICATION" : "QUOTATION")
                : (second == REDEMPTION ? "REDEMPTION" : "SETTLEMENT");
    }

    private int nearestDistance(Pattern pattern, String text, int position) {
        Matcher matcher = pattern.matcher(text);
        int nearest = Integer.MAX_VALUE;
        while (matcher.find()) nearest = Math.min(nearest, Math.abs(matcher.start() - position));
        return nearest;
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

    private record NumericAnchor(String ruleCode, Pattern pattern) {}
    private record TextAnchor(String ruleCode, Pattern pattern) {}

    public record ExtractedFundRule(String ruleCode, BigDecimal valueNumeric, String valueText,
            String unit, String evidenceText, BigDecimal confidence) {}
}
