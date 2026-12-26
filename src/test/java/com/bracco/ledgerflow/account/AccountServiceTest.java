
package com.bracco.ledgerflow.account;

import com.bracco.ledgerflow.user.User;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.dao.DataIntegrityViolationException;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AccountServiceTest {

    @Mock
    private AccountRepository accountRepository;

    @InjectMocks
    private AccountService accountService;

    private User owner;

    @BeforeEach
    void setUp() {
        owner = new User("Test Owner", null);
    }

    @Test
    void shouldCreateAccountSuccessfully() {
        when(accountRepository.existsByAccountNumberAndOwnerId(
                "ACC001", owner.getId()))
                .thenReturn(false);

        when(accountRepository.saveAndFlush(any(Account.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        Account account = accountService.createAccount(
                "ACC001",
                "John Doe",
                new BigDecimal("1000.00"),
                owner
        );

        assertNotNull(account);
        assertEquals("ACC001", account.getAccountNumber());
        assertEquals("John Doe", account.getAccountHolder());
        assertEquals(new BigDecimal("1000.00"), account.getBalance());
        assertEquals(owner, account.getOwner());

        verify(accountRepository).saveAndFlush(any(Account.class));
    }

    @Test
    void shouldRejectDuplicateAccountNumberForSameOwner() {
        when(accountRepository.existsByAccountNumberAndOwnerId(
                "ACC001", owner.getId()))
                .thenReturn(true);

        assertThrows(
                AccountAlreadyExistsException.class,
                () -> accountService.createAccount(
                        "ACC001",
                        "John Doe",
                        new BigDecimal("1000.00"),
                        owner
                )
        );

        verify(accountRepository, never()).saveAndFlush(any(Account.class));
    }

    @Test
    void shouldReturnConflictWhenDatabaseRejectsDuplicateAccountConcurrently() {
        when(accountRepository.existsByAccountNumberAndOwnerId(
                "ACC004", owner.getId()))
                .thenReturn(false);
        when(accountRepository.saveAndFlush(any(Account.class)))
                .thenThrow(new DataIntegrityViolationException(
                        "duplicate key violates uk_accounts_owner_account_number"));

        assertThrows(
                AccountAlreadyExistsException.class,
                () -> accountService.createAccount(
                        "ACC004",
                        "John Doe",
                        new BigDecimal("1000.00"),
                        owner
                )
        );
    }

    @Test
    void shouldRejectNegativeInitialBalance() {
        when(accountRepository.existsByAccountNumberAndOwnerId(
                "ACC002", owner.getId()))
                .thenReturn(false);

        assertThrows(
                IllegalArgumentException.class,
                () -> accountService.createAccount(
                        "ACC002",
                        "Jane Doe",
                        new BigDecimal("-100.00"),
                        owner
                )
        );

        verify(accountRepository, never()).saveAndFlush(any(Account.class));
    }

    @Test
    void shouldRejectAccountWithoutOwner() {
        assertThrows(
                IllegalArgumentException.class,
                () -> accountService.createAccount(
                        "ACC003",
                        "John Doe",
                        new BigDecimal("100.00"),
                        null
                )
        );

        verifyNoInteractions(accountRepository);
    }
}
