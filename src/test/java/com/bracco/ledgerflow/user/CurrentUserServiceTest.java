package com.bracco.ledgerflow.user;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class CurrentUserServiceTest {

    @Mock
    private UserRepository userRepository;

    @Mock
    private UserIdentityRepository identityRepository;

    private CurrentUserService currentUserService;

    @BeforeEach
    void setUp() {
        currentUserService = new CurrentUserService(
                userRepository,
                identityRepository
        );
    }

    @Test
    void shouldResolveLocalAuthenticatedUserByUserId() {
        User user = new User("Local User", null);
        LedgerFlowUserDetails principal = new LedgerFlowUserDetails(
                user.getId(),
                "local@example.com",
                "password-hash",
                true
        );
        when(userRepository.findById(user.getId()))
                .thenReturn(Optional.of(user));

        User result = currentUserService.getAuthenticatedUser(principal);

        assertSame(user, result);
        verify(userRepository).findById(user.getId());
        verifyNoInteractions(identityRepository);
    }

    @Test
    void shouldFailWhenLocalAuthenticatedUserNoLongerExists() {
        UUID userId = UUID.randomUUID();
        LedgerFlowUserDetails principal = new LedgerFlowUserDetails(
                userId,
                "deleted@example.com",
                "password-hash",
                true
        );
        when(userRepository.findById(userId)).thenReturn(Optional.empty());

        assertThrows(
                UsernameNotFoundException.class,
                () -> currentUserService.getAuthenticatedUser(principal)
        );
        verifyNoInteractions(identityRepository);
    }

    @Test
    void shouldResolveGoogleOidcPrincipalThroughExistingFlow() throws Exception {
        OidcUser principal = mock(OidcUser.class);
        when(principal.getIssuer()).thenReturn(new java.net.URL("https://accounts.google.com"));
        when(principal.getSubject()).thenReturn("google-subject");
        when(principal.getEmail()).thenReturn("google@example.com");
        when(principal.getFullName()).thenReturn("Google User");
        when(principal.getClaimAsString("picture")).thenReturn(null);
        when(principal.getClaimAsBoolean("email_verified")).thenReturn(true);

        User user = new User("Google User", null);
        when(identityRepository.findByProviderAndIssuerAndSubject(
                "google",
                "https://accounts.google.com",
                "google-subject"
        )).thenReturn(Optional.empty());
        when(userRepository.save(any(User.class))).thenReturn(user);

        User result = currentUserService.getAuthenticatedUser(principal);

        assertSame(user, result);
        verify(identityRepository).save(any(UserIdentity.class));
    }

    @Test
    void shouldRejectUnsupportedPrincipal() {
        assertThrows(
                IllegalArgumentException.class,
                () -> currentUserService.getAuthenticatedUser("anonymous")
        );
        verifyNoInteractions(userRepository, identityRepository);
    }
}
