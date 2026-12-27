package com.bracco.ledgerflow.investor;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.bracco.ledgerflow.investor.dto.InvestorResponse;
import com.bracco.ledgerflow.user.User;
import org.junit.jupiter.api.Test;

class InvestorResponseTest {

    @Test
    void shouldMaskPersonalDocumentNumberInApiResponse() {
        User owner = new User("Investor Owner", null);
        Investor investor = new Investor(
                owner, InvestorType.INDIVIDUAL, "Jane Investor", "jane investor",
                "52998224725", null, null);

        InvestorResponse response = InvestorResponse.from(investor);

        assertEquals("*******4725", response.documentNumber());
    }
}
