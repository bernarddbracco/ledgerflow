package com.bracco.ledgerflow.portfolio;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import com.bracco.ledgerflow.user.User;
import com.bracco.ledgerflow.investor.Investor;
import com.bracco.ledgerflow.investor.InvestorArchivedException;
import com.bracco.ledgerflow.investor.InvestorNotFoundException;
import com.bracco.ledgerflow.investor.InvestorRepository;
import com.bracco.ledgerflow.investor.InvestorType;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class PortfolioServiceTest {

    @Mock
    private PortfolioRepository portfolioRepository;

    @Mock
    private InvestorRepository investorRepository;

    @InjectMocks
    private PortfolioService portfolioService;

    @Test
    void shouldCreatePortfolioWithBRLAsDefaultCurrency() {
        User owner = new User("Portfolio Owner", null);
        Investor investor = new Investor(
                owner, InvestorType.INDIVIDUAL, "Jane Investor", "jane investor",
                "52998224725", "jane@example.com", null);
        when(investorRepository.findByIdAndOwnerId(investor.getId(), owner.getId()))
                .thenReturn(Optional.of(investor));
        when(portfolioRepository.existsByOwnerIdAndNormalizedName(owner.getId(), "long term"))
                .thenReturn(false);
        when(portfolioRepository.saveAndFlush(any(Portfolio.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        Portfolio portfolio = portfolioService.create(
                " Long Term ", " Retirement allocation ", null, investor.getId(), owner);

        assertEquals("Long Term", portfolio.getName());
        assertEquals("Retirement allocation", portfolio.getDescription());
        assertEquals("BRL", portfolio.getBaseCurrency());
        assertEquals(PortfolioStatus.ACTIVE, portfolio.getStatus());
        assertEquals(owner.getId(), portfolio.getOwner().getId());
    }

    @Test
    void shouldRejectDuplicatePortfolioNameForSameOwner() {
        User owner = new User("Portfolio Owner", null);
        Investor investor = new Investor(
                owner, InvestorType.INDIVIDUAL, "Jane Investor", "jane investor",
                "52998224725", "jane@example.com", null);
        when(investorRepository.findByIdAndOwnerId(investor.getId(), owner.getId()))
                .thenReturn(Optional.of(investor));
        when(portfolioRepository.existsByOwnerIdAndNormalizedName(owner.getId(), "long term"))
                .thenReturn(true);

        assertThrows(PortfolioAlreadyExistsException.class, () ->
                portfolioService.create("Long Term", null, "BRL", investor.getId(), owner));
    }

    @Test
    void shouldPreventChangesAfterPortfolioIsArchived() {
        User owner = new User("Portfolio Owner", null);
        Portfolio portfolio = new Portfolio("Long Term", "long term", null, "BRL", owner);
        portfolio.archive();

        assertThrows(PortfolioArchivedException.class, () ->
                portfolio.updateDetails("New Name", "new name", null, "BRL", "BR", null));
    }


    @Test
    void shouldCreatePortfolioForOwnedInvestor() {
        User owner = new User("Portfolio Owner", null);
        Investor investor = new Investor(
                owner, InvestorType.INDIVIDUAL, "Jane Investor", "jane investor",
                "52998224725", "jane@example.com", null);
        when(investorRepository.findByIdAndOwnerId(investor.getId(), owner.getId()))
                .thenReturn(Optional.of(investor));
        when(portfolioRepository.existsByOwnerIdAndNormalizedName(owner.getId(), "retirement"))
                .thenReturn(false);
        when(portfolioRepository.saveAndFlush(any(Portfolio.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        Portfolio portfolio = portfolioService.create(
                "Retirement", null, "BRL", investor.getId(), owner);

        assertEquals(investor.getId(), portfolio.getInvestor().getId());
    }

    @Test
    void shouldRejectInvestorThatDoesNotBelongToOwner() {
        User owner = new User("Portfolio Owner", null);
        when(investorRepository.findByIdAndOwnerId(any(), org.mockito.ArgumentMatchers.eq(owner.getId())))
                .thenReturn(Optional.empty());

        assertThrows(InvestorNotFoundException.class, () ->
                portfolioService.create("Retirement", null, "BRL", java.util.UUID.randomUUID(), owner));
    }

    @Test
    void shouldRejectArchivedInvestorForNewPortfolio() {
        User owner = new User("Portfolio Owner", null);
        Investor investor = new Investor(
                owner, InvestorType.INDIVIDUAL, "Jane Investor", "jane investor",
                null, null, null);
        investor.archive();
        when(investorRepository.findByIdAndOwnerId(investor.getId(), owner.getId()))
                .thenReturn(Optional.of(investor));

        assertThrows(InvestorArchivedException.class, () ->
                portfolioService.create("Retirement", null, "BRL", investor.getId(), owner));
    }

    @Test
    void shouldUpdatePortfolioDetailsAndInvestor() {
        User owner = new User("Portfolio Owner", null);
        Investor previousInvestor = new Investor(
                owner, InvestorType.INDIVIDUAL, "Previous Investor", "previous investor",
                "52998224725", null, null);
        Investor newInvestor = new Investor(
                owner, InvestorType.INDIVIDUAL, "New Investor", "new investor",
                "11144477735", null, null);
        Portfolio portfolio = new Portfolio(
                "Retirement", "retirement", "Old description", "BRL", "BR", owner, previousInvestor);

        when(portfolioRepository.findByIdAndOwnerId(portfolio.getId(), owner.getId()))
                .thenReturn(Optional.of(portfolio));
        when(portfolioRepository.existsByOwnerIdAndNormalizedName(owner.getId(), "retirement updated"))
                .thenReturn(false);
        when(investorRepository.findByIdAndOwnerId(newInvestor.getId(), owner.getId()))
                .thenReturn(Optional.of(newInvestor));
        when(portfolioRepository.saveAndFlush(any(Portfolio.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        Portfolio updated = portfolioService.update(
                portfolio.getId(), "Retirement Updated", "New description", "USD",
                "US", newInvestor.getId(), owner.getId());

        assertEquals("Retirement Updated", updated.getName());
        assertEquals("New description", updated.getDescription());
        assertEquals("USD", updated.getBaseCurrency());
        assertEquals("US", updated.getCountryCode());
        assertEquals(newInvestor.getId(), updated.getInvestor().getId());
    }

    @Test
    void shouldRejectPortfolioWithoutInvestor() {
        User owner = new User("Portfolio Owner", null);

        assertThrows(IllegalArgumentException.class, () ->
                portfolioService.create("Retirement", null, "BRL", owner));
    }

    @Test
    void shouldRejectUnknownCurrency() {
        User owner = new User("Portfolio Owner", null);

        assertThrows(IllegalArgumentException.class, () ->
                portfolioService.create("Long Term", null, "ZZZ", owner));
    }
}
