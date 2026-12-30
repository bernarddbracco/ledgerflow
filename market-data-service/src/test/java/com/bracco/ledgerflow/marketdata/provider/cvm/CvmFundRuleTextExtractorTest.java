package com.bracco.ledgerflow.marketdata.provider.cvm;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class CvmFundRuleTextExtractorTest {

    private final CvmFundRuleTextExtractor extractor = new CvmFundRuleTextExtractor();

    @Test
    void extractsEssentialApplicationAndRedemptionDeadlinesWithDayBasis() {
        String text = """
                A liquidação da aplicação ocorrerá em D+1 dias úteis.
                A cotização do resgate será realizada em 5 dias corridos.
                O pagamento do resgate ocorrerá em D+2 úteis.
                """;

        var rules = extractor.extract(text);

        assertEquals(3, rules.size());
        assertEquals("applicationSettlement", rules.get(0).ruleCode());
        assertEquals("BUSINESS_DAYS", rules.get(0).unit());
        assertEquals("redemptionQuotation", rules.get(1).ruleCode());
        assertEquals("CALENDAR_DAYS", rules.get(1).unit());
        assertEquals("redemptionSettlement", rules.get(2).ruleCode());
        assertEquals("BUSINESS_DAYS", rules.get(2).unit());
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
        assertEquals(new java.math.BigDecimal("1.50"), rules.get(0).valueNumeric());
        assertEquals("minimumApplication", rules.get(1).ruleCode());
        assertEquals("AMOUNT", rules.get(1).unit());
        assertEquals(new java.math.BigDecimal("1000.00"), rules.get(1).valueNumeric());
    }

    @Test
    void doesNotGuessDayBasisWhenDocumentOnlySaysDPlusNumber() {
        var rules = extractor.extract("O pagamento do resgate ocorrerá em D+2.");

        assertEquals(0, rules.size());
    }
}
