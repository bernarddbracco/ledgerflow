package com.bracco.ledgerflow.marketdata.provider.cvm;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import org.junit.jupiter.api.Test;

class CvmFundRuleTextExtractorTest {

    private final CvmFundRuleTextExtractor extractor = new CvmFundRuleTextExtractor();

    @Test
    void extractsAllFourOperationalDeadlinesAndExplicitDayBasis() {
        String text = """
                A cotização da aplicação ocorrerá em D+0 dias úteis.
                A liquidação da aplicação ocorrerá em D+1 dias úteis.
                A conversão do resgate será realizada em 30 dias corridos.
                O pagamento do resgate ocorrerá em D+2 úteis.
                """;

        var rules = extractor.extract(text);

        assertEquals(4, rules.size());
        assertRule(rules.get(0), "applicationQuotation", "BUSINESS_DAYS", "0");
        assertRule(rules.get(1), "applicationSettlement", "BUSINESS_DAYS", "1");
        assertRule(rules.get(2), "redemptionQuotation", "CALENDAR_DAYS", "30");
        assertRule(rules.get(3), "redemptionSettlement", "BUSINESS_DAYS", "2");
        assertTrue(rules.stream().allMatch(rule -> !rule.evidenceText().isBlank()));
    }

    @Test
    void extractsCutoffTimesForApplicationAndRedemption() {
        var rules = extractor.extract("""
                Os pedidos de aplicação devem ser enviados até às 14h30.
                Os pedidos de resgate devem ser enviados até as 13:00.
                """);

        assertEquals(2, rules.size());
        assertEquals("applicationCutoffTime", rules.get(0).ruleCode());
        assertEquals("14:30", rules.get(0).valueText());
        assertEquals("redemptionCutoffTime", rules.get(1).ruleCode());
        assertEquals("13:00", rules.get(1).valueText());
        assertEquals("TEXT", rules.get(0).unit());
    }

    @Test
    void extractsRedemptionGracePeriodOnlyWhenDayBasisIsExplicit() {
        var rules = extractor.extract("O prazo de carência para resgate é de 90 dias corridos.");

        assertEquals(1, rules.size());
        assertRule(rules.getFirst(), "redemptionGracePeriod", "CALENDAR_DAYS", "90");
    }

    @Test
    void extractsFeesAndMinimumApplicationAsSecondaryRules() {
        var rules = extractor.extract("""
                Taxa de administração de 1,50% ao ano.
                Aplicação mínima de R$ 1.000,00.
                """);

        assertEquals(2, rules.size());
        assertEquals("administrationFee", rules.get(0).ruleCode());
        assertEquals("PERCENTAGE", rules.get(0).unit());
        assertEquals(new BigDecimal("1.50"), rules.get(0).valueNumeric());
        assertEquals("minimumApplication", rules.get(1).ruleCode());
        assertEquals("AMOUNT", rules.get(1).unit());
        assertEquals(new BigDecimal("1000.00"), rules.get(1).valueNumeric());
    }

    @Test
    void doesNotGuessDayBasisWhenDocumentOnlySaysDPlusNumber() {
        var rules = extractor.extract("O pagamento do resgate ocorrerá em D+2.");

        assertEquals(0, rules.size());
    }

    private void assertRule(CvmFundRuleTextExtractor.ExtractedFundRule rule,
            String code, String unit, String value) {
        assertEquals(code, rule.ruleCode());
        assertEquals(unit, rule.unit());
        assertEquals(new BigDecimal(value), rule.valueNumeric());
    }
}
