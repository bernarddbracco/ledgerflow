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
    private static final List<RuleAnchor> ANCHORS = List.of(
            new RuleAnchor("applicationSettlement", Pattern.compile(
                    "(?i)(?:liquida[cç][aã]o|pagamento)[^.;]{0,100}aplica[cç][aã]o")),
            new RuleAnchor("redemptionQuotation", Pattern.compile(
                    "(?i)(?:c[oó]tiza[cç][aã]o|convers[aã]o)[^.;]{0,120}resgate|resgate[^.;]{0,120}(?:c[oó]tiza[cç][aã]o|convers[aã]o)")),
            new RuleAnchor("redemptionSettlement", Pattern.compile(
                    "(?i)(?:pagamento|liquida[cç][aã]o)[^.;]{0,100}resgate")),
            new RuleAnchor("applicationQuotation", Pattern.compile(
                    "(?i)(?:c[oó]tiza[cç][aã]o|convers[aã]o)[^.;]{0,120}aplica[cç][aã]o"))
    );

    public List<ExtractedFundRule> extract(String documentText) {
        if (documentText == null || documentText.isBlank()) return List.of();
        String text = documentText.replace('\u00a0', ' ').replaceAll("[\\t ]+", " ");
        List<ExtractedFundRule> result = new ArrayList<>();
        for (RuleAnchor anchor : ANCHORS) {
            Matcher matcher = anchor.pattern().matcher(text);
            while (matcher.find()) {
                int start = Math.max(0, matcher.start() - 120);
                int end = Math.min(text.length(), matcher.end() + 220);
                String evidence = text.substring(start, end).replaceAll("\\s+", " ").trim();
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
                String unit = normalize(dayKind).contains("util") ? "BUSINESS_DAYS" : "CALENDAR_DAYS";
                result.add(new ExtractedFundRule(anchor.ruleCode(), new BigDecimal(number), unit,
                        evidence.length() > 4000 ? evidence.substring(0, 4000) : evidence, new BigDecimal("0.85")));
                break;
            }
        }
        return List.copyOf(result);
    }

    private String normalize(String value) {
        return Normalizer.normalize(value, Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT);
    }

    private record RuleAnchor(String ruleCode, Pattern pattern) {}

    public record ExtractedFundRule(String ruleCode, BigDecimal valueNumeric, String unit,
            String evidenceText, BigDecimal confidence) {}
}
