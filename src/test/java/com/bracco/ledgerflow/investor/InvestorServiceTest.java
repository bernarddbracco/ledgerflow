package com.bracco.ledgerflow.investor;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import com.bracco.ledgerflow.user.User;
import java.time.LocalDate;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class InvestorServiceTest {

    @Mock
    private InvestorRepository investorRepository;

    @InjectMocks
    private InvestorService investorService;

    @Test
    void shouldCreateIndividualInvestorAndNormalizeCpf() {
        User owner = new User("Investor Owner", null);
        when(investorRepository.existsByOwnerIdAndNormalizedName(owner.getId(), "jane investor"))
                .thenReturn(false);
        when(investorRepository.existsByOwnerIdAndDocumentNumber(owner.getId(), "52998224725"))
                .thenReturn(false);
        when(investorRepository.saveAndFlush(any(Investor.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        Investor investor = investorService.create(
                InvestorType.INDIVIDUAL,
                " Jane Investor ",
                "529.982.247-25",
                "JANE@EXAMPLE.COM",
                "+55 31 99999-9999",
                owner
        );

        assertEquals(InvestorType.INDIVIDUAL, investor.getType());
        assertEquals("Jane Investor", investor.getName());
        assertEquals("52998224725", investor.getDocumentNumber());
        assertEquals("jane@example.com", investor.getEmail());
        assertEquals("BR", investor.getNationalityCountryCode());
        assertEquals(owner.getId(), investor.getOwner().getId());
    }

    @Test
    void shouldKeepNationalitySeparateFromBrazilianTaxResidence() {
        User owner = new User("Foreign National Resident", null);
        when(investorRepository.existsByOwnerIdAndNormalizedName(owner.getId(), "foreign national resident"))
                .thenReturn(false);
        when(investorRepository.existsByOwnerIdAndDocumentNumber(owner.getId(), "52998224725"))
                .thenReturn(false);
        when(investorRepository.saveAndFlush(any(Investor.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        Investor investor = investorService.create(
                InvestorType.INDIVIDUAL, "Foreign National Resident", "529.982.247-25",
                null, null, "US", "BR", "BRAZIL_RESIDENT", null, null,
                "NON_FAVORED", "NOT_APPLICABLE", null, null, null, null, null,
                null, "NOT_APPLICABLE", false, LocalDate.of(2026, 12, 31), owner);

        assertEquals("US", investor.getNationalityCountryCode());
        assertEquals("BR", investor.getTaxResidenceCountryCode());
        assertEquals("BRAZIL_RESIDENT", investor.getTaxResidencyStatus());
    }

    @Test
    void shouldCreateInstitutionalInvestorWithValidCnpj() {
        User owner = new User("Investor Owner", null);
        when(investorRepository.existsByOwnerIdAndNormalizedName(owner.getId(), "sample asset manager"))
                .thenReturn(false);
        when(investorRepository.existsByOwnerIdAndDocumentNumber(owner.getId(), "11222333000181"))
                .thenReturn(false);
        when(investorRepository.saveAndFlush(any(Investor.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        Investor investor = investorService.create(
                InvestorType.INSTITUTIONAL,
                "Sample Asset Manager",
                "11.222.333/0001-81",
                null,
                null,
                owner
        );

        assertEquals(InvestorType.INSTITUTIONAL, investor.getType());
        assertEquals("11222333000181", investor.getDocumentNumber());
    }

    @Test
    void shouldRejectInvalidCpfCheckDigits() {
        User owner = new User("Investor Owner", null);

        assertThrows(IllegalArgumentException.class, () ->
                investorService.create(
                        InvestorType.INDIVIDUAL,
                        "Invalid CPF",
                        "111.111.111-11",
                        null,
                        null,
                        owner
                ));
    }

    @Test
    void shouldRejectDuplicateInvestorNameForSameOwner() {
        User owner = new User("Investor Owner", null);
        when(investorRepository.existsByOwnerIdAndNormalizedName(owner.getId(), "jane investor"))
                .thenReturn(true);

        assertThrows(InvestorAlreadyExistsException.class, () ->
                investorService.create(
                        InvestorType.INDIVIDUAL,
                        "Jane Investor",
                        null,
                        null,
                        null,
                        owner
                ));
    }

    @Test
    void shouldRejectDuplicateDocumentNumberForSameOwner() {
        User owner = new User("Investor Owner", null);
        when(investorRepository.existsByOwnerIdAndNormalizedName(owner.getId(), "another investor"))
                .thenReturn(false);
        when(investorRepository.existsByOwnerIdAndDocumentNumber(owner.getId(), "52998224725"))
                .thenReturn(true);

        assertThrows(InvestorAlreadyExistsException.class, () ->
                investorService.create(
                        InvestorType.INDIVIDUAL,
                        "Another Investor",
                        "52998224725",
                        null,
                        null,
                        owner
                ));
    }
}
