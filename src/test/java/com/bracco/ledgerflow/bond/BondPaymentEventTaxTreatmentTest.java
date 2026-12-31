package com.bracco.ledgerflow.bond;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.bracco.ledgerflow.investor.Investor;
import com.bracco.ledgerflow.investor.InvestorType;
import com.bracco.ledgerflow.user.User;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;

class BondPaymentEventTaxTreatmentTest {
    private static final LocalDate PAYMENT_DATE = LocalDate.of(2026, 12, 31);

    private final BondPaymentEventService service =
            new BondPaymentEventService(null, null, null, null, null, null, null);

    @Test
    void brazilianResidentIndividualWithForeignBondUsesAnnualEstimateReviewRegime() {
        Investor investor = investor(InvestorType.INDIVIDUAL, "BR", "BRAZIL_RESIDENT",
                "NON_FAVORED", "NOT_APPLICABLE", false, null);
        var treatment = service.resolveTaxTreatment(investor, foreignBond(), "STANDARD_REGRESSIVE",
                PAYMENT_DATE, CreateBondPaymentEventRequest.EventType.COUPON);

        assertEquals("ANNUAL_TAX_ESTIMATE", treatment.collectionMode());
        assertEquals("FLAT_15", treatment.calculationRegime());
    }

    @Test
    void brazilianResidentForeignBondMaturityRequiresReview() {
        Investor investor = investor(InvestorType.INDIVIDUAL, "BR", "BRAZIL_RESIDENT",
                "NON_FAVORED", "NOT_APPLICABLE", false, null);
        var treatment = service.resolveTaxTreatment(investor, foreignBond(), "STANDARD_REGRESSIVE",
                PAYMENT_DATE, CreateBondPaymentEventRequest.EventType.MATURITY);

        assertEquals("ANNUAL_TAX_ESTIMATE", treatment.collectionMode());
        assertEquals("REVIEW", treatment.calculationRegime());
    }

    @Test
    void nonResidentInstitutionalInvestorRequiresSpecificReview() {
        Investor investor = investor(InvestorType.INSTITUTIONAL, "US", "BRAZIL_NON_RESIDENT",
                "NON_FAVORED", "STANDARD", false, "COMPANY");
        var treatment = service.resolveTaxTreatment(investor, brazilianBond(), "STANDARD_REGRESSIVE",
                PAYMENT_DATE, CreateBondPaymentEventRequest.EventType.COUPON);

        assertEquals("REVIEW", treatment.calculationRegime());
    }

    @Test
    void favoredJurisdictionNonResidentRequiresSpecificReview() {
        Investor investor = investor(InvestorType.INDIVIDUAL, "PA", "BRAZIL_NON_RESIDENT",
                "FAVORED", "STANDARD", false, null);
        var treatment = service.resolveTaxTreatment(investor, brazilianBond(), "STANDARD_REGRESSIVE",
                PAYMENT_DATE, CreateBondPaymentEventRequest.EventType.COUPON);

        assertEquals("REVIEW", treatment.calculationRegime());
    }

    @Test
    void treatyBenefitClaimRequiresDocumentReviewInsteadOfAssumingDomesticRate() {
        Investor investor = investor(InvestorType.INDIVIDUAL, "US", "BRAZIL_NON_RESIDENT",
                "NON_FAVORED", "STANDARD", true, null);
        var treatment = service.resolveTaxTreatment(investor, brazilianBond(), "STANDARD_REGRESSIVE",
                PAYMENT_DATE, CreateBondPaymentEventRequest.EventType.COUPON);

        assertEquals("REVIEW", treatment.calculationRegime());
    }

    private Investor investor(InvestorType type, String residenceCountry, String residencyStatus,
            String jurisdiction, String nonResidentRegime, boolean treatyClaimed, String entityType) {
        return new Investor(new User("Tax treatment test", null), type, "Investor", "investor",
                null, null, null, "BR", residenceCountry, residencyStatus, null, null,
                jurisdiction, nonResidentRegime, null, null, null, null,
                treatyClaimed ? "Treaty evidence" : null, entityType,
                type == InvestorType.INSTITUTIONAL ? "LUCRO_REAL" : "NOT_APPLICABLE",
                treatyClaimed, LocalDate.of(2020, 1, 1));
    }

    private BondPaymentEventService.BondTerms foreignBond() {
        return new BondPaymentEventService.BondTerms("US-BOND", PAYMENT_DATE.plusYears(5),
                PAYMENT_DATE.minusYears(1), PAYMENT_DATE.minusYears(1), "US", "CORPORATE", "NONE");
    }

    private BondPaymentEventService.BondTerms brazilianBond() {
        return new BondPaymentEventService.BondTerms("BR-BOND", PAYMENT_DATE.plusYears(5),
                PAYMENT_DATE.minusYears(1), PAYMENT_DATE.minusYears(1), "BR", "CORPORATE", "NONE");
    }
}

