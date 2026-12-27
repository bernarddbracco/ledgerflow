package com.bracco.ledgerflow.portfolio;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import com.bracco.ledgerflow.user.User;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class PortfolioServiceTest {

    @Mock
    private PortfolioRepository portfolioRepository;

    @InjectMocks
    private PortfolioService portfolioService;

    @Test
    void shouldCreatePortfolioWithBRLAsDefaultCurrency() {
        User owner = new User("Portfolio Owner", null);
        when(portfolioRepository.existsByOwnerIdAndNormalizedName(owner.getId(), "long term"))
                .thenReturn(false);
        when(portfolioRepository.saveAndFlush(any(Portfolio.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        Portfolio portfolio = portfolioService.create(
                " Long Term ", " Retirement allocation ", null, owner);

        assertEquals("Long Term", portfolio.getName());
        assertEquals("Retirement allocation", portfolio.getDescription());
        assertEquals("BRL", portfolio.getBaseCurrency());
        assertEquals(PortfolioStatus.ACTIVE, portfolio.getStatus());
        assertEquals(owner.getId(), portfolio.getOwner().getId());
    }

    @Test
    void shouldRejectDuplicatePortfolioNameForSameOwner() {
        User owner = new User("Portfolio Owner", null);
        when(portfolioRepository.existsByOwnerIdAndNameIgnoreCase(owner.getId(), "Long Term"))
                .thenReturn(true);

        assertThrows(PortfolioAlreadyExistsException.class, () ->
                portfolioService.create("Long Term", null, "BRL", owner));
    }

    @Test
    void shouldPreventChangesAfterPortfolioIsArchived() {
        User owner = new User("Portfolio Owner", null);
        Portfolio portfolio = new Portfolio("Long Term", "long term", null, "BRL", owner);
        portfolio.archive();

        assertThrows(PortfolioArchivedException.class, () ->
                portfolio.updateDetails("New Name", "new name", null));
    }

    @Test
    void shouldRejectUnknownCurrency() {
        User owner = new User("Portfolio Owner", null);

        assertThrows(IllegalArgumentException.class, () ->
                portfolioService.create("Long Term", null, "ZZZ", owner));
    }
}
