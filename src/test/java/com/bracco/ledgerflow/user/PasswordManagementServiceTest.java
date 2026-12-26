package com.bracco.ledgerflow.user;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

@ExtendWith(MockitoExtension.class)
class PasswordManagementServiceTest {
    @Mock LocalCredentialRepository credentials;
    @Mock PasswordResetTokenRepository tokens;
    @Mock PasswordEncoder encoder;
    @Mock PasswordResetEmailService emailService;
    @InjectMocks PasswordManagementService service;

    @Test
    void doesNotSendResetEmailForUnknownOrUnverifiedAccounts() {
        when(credentials.findByEmail("unknown@example.com")).thenReturn(Optional.empty());
        service.requestReset(" Unknown@Example.com ");
        verifyNoInteractions(emailService);

        LocalCredential unverified = mock(LocalCredential.class);
        when(credentials.findByEmail("pending@example.com")).thenReturn(Optional.of(unverified));
        when(unverified.isEmailVerified()).thenReturn(false);
        service.requestReset("pending@example.com");
        verifyNoInteractions(emailService);
    }

    @Test
    void changesPasswordOnlyAfterCurrentPasswordMatches() {
        UUID userId = UUID.randomUUID();
        LocalCredential credential = mock(LocalCredential.class);
        when(credentials.findByUserId(userId)).thenReturn(Optional.of(credential));
        when(credential.getPasswordHash()).thenReturn("old-hash");
        when(encoder.matches("CurrentPassword123!", "old-hash")).thenReturn(true);
        when(encoder.encode("NewPassword123!")).thenReturn("new-hash");
        when(tokens.findAllByCredential(credential)).thenReturn(List.of());

        service.changePassword(userId, "CurrentPassword123!", "NewPassword123!");

        verify(credential).changePassword("new-hash");
    }

    @Test
    void rejectsChangeWhenCurrentPasswordIsWrong() {
        UUID userId = UUID.randomUUID();
        LocalCredential credential = mock(LocalCredential.class);
        when(credentials.findByUserId(userId)).thenReturn(Optional.of(credential));
        when(credential.getPasswordHash()).thenReturn("old-hash");
        when(encoder.matches("wrong", "old-hash")).thenReturn(false);

        assertThatThrownBy(() -> service.changePassword(userId, "wrong", "NewPassword123!"))
                .isInstanceOf(InvalidCredentialsException.class);
        verify(credential, never()).changePassword(any());
    }

    @Test
    void consumesResetTokenAndUpdatesPassword() {
        PasswordResetToken resetToken = mock(PasswordResetToken.class);
        LocalCredential credential = mock(LocalCredential.class);
        when(tokens.findByTokenHash(any())).thenReturn(Optional.of(resetToken));
        when(resetToken.isValidAt(any())).thenReturn(true);
        when(resetToken.getCredential()).thenReturn(credential);
        when(encoder.encode("NewPassword123!")).thenReturn("new-hash");
        when(tokens.findAllByCredential(credential)).thenReturn(List.of(resetToken));

        service.resetPassword("opaque-token", "NewPassword123!");

        verify(credential).changePassword("new-hash");
        verify(resetToken).markAsUsed(any());
    }
}
