package com.bracco.ledgerflow.user;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.crypto.password.PasswordEncoder;

import com.bracco.ledgerflow.user.dto.RegisterRequest;
import com.bracco.ledgerflow.user.dto.ResendVerificationRequest;

class AuthServiceEmailFailureTest {

    private final AuthenticationManager authenticationManager =
            mock(AuthenticationManager.class);
    private final UserRepository userRepository = mock(UserRepository.class);
    private final LocalCredentialRepository credentialRepository =
            mock(LocalCredentialRepository.class);
    private final EmailVerificationRepository verificationRepository =
            mock(EmailVerificationRepository.class);
    private final PasswordEncoder passwordEncoder = mock(PasswordEncoder.class);
    private final VerificationEmailService emailService =
            mock(VerificationEmailService.class);

    private AuthService authService() {
        return new AuthService(
                authenticationManager,
                userRepository,
                credentialRepository,
                verificationRepository,
                passwordEncoder,
                emailService
        );
    }

    @Test
    void registrationPropagatesEmailDeliveryFailure() {
        when(userRepository.save(any(User.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        when(credentialRepository.save(any(LocalCredential.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        when(verificationRepository.save(any(EmailVerification.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        when(passwordEncoder.encode("password123"))
                .thenReturn("encoded-password");
        doThrow(new EmailDeliveryException("Unable to send verification email"))
                .when(emailService)
                .sendVerificationEmail(eq("person@example.com"), any(String.class));

        assertThatThrownBy(() -> authService().register(new RegisterRequest(
                "person@example.com",
                "password123",
                "Person"
        ))).isInstanceOf(EmailDeliveryException.class);
    }

    @Test
    void resendPropagatesEmailDeliveryFailure() {
        User user = new User("Person", null);
        LocalCredential credential =
                new LocalCredential(user, "person@example.com", "encoded-password");
        when(credentialRepository.findByEmail("person@example.com"))
                .thenReturn(Optional.of(credential));
        when(verificationRepository.findAllByCredential(credential))
                .thenReturn(List.of());
        when(verificationRepository.save(any(EmailVerification.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        doThrow(new EmailDeliveryException("Unable to send verification email"))
                .when(emailService)
                .sendVerificationEmail(eq("person@example.com"), any(String.class));

        assertThatThrownBy(() -> authService().resendVerification(
                new ResendVerificationRequest("person@example.com")
        )).isInstanceOf(EmailDeliveryException.class);
    }
}
