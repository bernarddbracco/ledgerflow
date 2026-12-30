package com.bracco.ledgerflow.user;

import com.bracco.ledgerflow.user.dto.LoginRequest;
import com.bracco.ledgerflow.user.dto.RegisterRequest;
import com.bracco.ledgerflow.user.dto.ResendVerificationRequest;
import com.bracco.ledgerflow.user.dto.VerifyEmailRequest;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.DisabledException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Locale;

@Service
public class AuthService {

    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private final AuthenticationManager authenticationManager;
    private final UserRepository userRepository;
    private final LocalCredentialRepository credentialRepository;
    private final EmailVerificationRepository verificationRepository;
    private final PasswordEncoder passwordEncoder;
    private final VerificationEmailService emailService;

    public AuthService(
            AuthenticationManager authenticationManager,
            UserRepository userRepository,
            LocalCredentialRepository credentialRepository,
            EmailVerificationRepository verificationRepository,
            PasswordEncoder passwordEncoder,
            VerificationEmailService emailService) {

        this.authenticationManager = authenticationManager;
        this.userRepository = userRepository;
        this.credentialRepository = credentialRepository;
        this.verificationRepository = verificationRepository;
        this.passwordEncoder = passwordEncoder;
        this.emailService = emailService;
    }

    public Authentication authenticate(LoginRequest request) {

        String normalizedEmail =
                normalizeEmail(request.email());

        try {
            return authenticationManager.authenticate(
                    UsernamePasswordAuthenticationToken.unauthenticated(
                            normalizedEmail,
                            request.password()
                    )
            );
        } catch (DisabledException exception) {
            throw new EmailNotVerifiedException(
                    "Email address has not been verified");
        } catch (AuthenticationException exception) {
            throw new InvalidCredentialsException(
                    "Invalid email or password");
        }
    }

    @Transactional
    public void register(RegisterRequest request) {

        String email = normalizeEmail(request.email());

        if (credentialRepository.existsByEmail(email)) {
            throw new DuplicateEmailException(
                    "This email is already registered");
        }

        User user = userRepository.save(
                new User(request.name().trim(), null)
        );

        LocalCredential credential;
        try {
            credential = credentialRepository.saveAndFlush(
                    new LocalCredential(
                            user,
                            email,
                            passwordEncoder.encode(request.password())
                    )
            );
        } catch (DataIntegrityViolationException exception) {
            if (hasConstraint(exception, "uk_local_credentials_email")) {
                throw new DuplicateEmailException(
                        "This email is already registered");
            }
            throw exception;
        }

        String token = generateToken();

        EmailVerification verification = new EmailVerification(
                credential,
                hashToken(token),
                Instant.now().plus(24, ChronoUnit.HOURS)
        );

        verificationRepository.save(verification);

        emailService.sendVerificationEmail(email, token);
    }

    @Transactional
    public void verifyEmail(VerifyEmailRequest request) {

        String tokenHash = hashToken(request.token());

        EmailVerification verification = verificationRepository
                .findByTokenHash(tokenHash)
                .orElseThrow(() -> new InvalidVerificationTokenException(
                        "Invalid or expired verification token"));

        Instant now = Instant.now();

        if (!verification.isValidAt(now)) {
            throw new InvalidVerificationTokenException(
                    "Invalid or expired verification token");
        }

        verification.getCredential().verifyEmail();
        verification.markAsUsed(now);
    }

    @Transactional
    public void resendVerification(ResendVerificationRequest request) {

        String email = normalizeEmail(request.email());
        LocalCredential credential = credentialRepository.findByEmail(email).orElse(null);

        if (credential == null || credential.isEmailVerified()) {
            return;
        }

        Instant now = Instant.now();
        for (EmailVerification verification :
                verificationRepository.findAllByCredential(credential)) {
            verification.markAsUsed(now);
        }

        String token = generateToken();
        EmailVerification verification = new EmailVerification(
                credential,
                hashToken(token),
                now.plus(24, ChronoUnit.HOURS)
        );
        verificationRepository.save(verification);
        emailService.sendVerificationEmail(email, token);
    }

    private boolean hasConstraint(Throwable exception, String constraintName) {
        for (Throwable cause = exception; cause != null; cause = cause.getCause()) {
            if (cause.getMessage() != null
                    && cause.getMessage().contains(constraintName)) {
                return true;
            }
        }
        return false;
    }

    private String normalizeEmail(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }

    private String generateToken() {

        byte[] randomBytes = new byte[32];
        SECURE_RANDOM.nextBytes(randomBytes);

        return Base64.getUrlEncoder()
                .withoutPadding()
                .encodeToString(randomBytes);
    }

    private String hashToken(String token) {

        try {
            MessageDigest digest =
                    MessageDigest.getInstance("SHA-256");

            byte[] hash = digest.digest(
                    token.getBytes(StandardCharsets.UTF_8)
            );

            return HexFormat.of().formatHex(hash);

        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException(
                    "SHA-256 algorithm is unavailable",
                    exception
            );
        }
    }
}
