package com.bracco.ledgerflow.user;

import org.springframework.security.crypto.password.PasswordEncoder;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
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
import java.util.UUID;

@Service
public class PasswordManagementService {
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final Logger log = LoggerFactory.getLogger(PasswordManagementService.class);
    private final LocalCredentialRepository credentials;
    private final PasswordResetTokenRepository tokens;
    private final PasswordEncoder encoder;
    private final PasswordResetEmailService emailService;

    public PasswordManagementService(LocalCredentialRepository credentials,
            PasswordResetTokenRepository tokens, PasswordEncoder encoder,
            PasswordResetEmailService emailService) {
        this.credentials = credentials;
        this.tokens = tokens;
        this.encoder = encoder;
        this.emailService = emailService;
    }

    @Transactional
    public void requestReset(String rawEmail) {
        String email = rawEmail.trim().toLowerCase(Locale.ROOT);
        LocalCredential credential = credentials.findByEmail(email).orElse(null);
        if (credential == null || !credential.isEmailVerified()) return;

        Instant now = Instant.now();
        tokens.findAllByCredential(credential).forEach(token -> token.markAsUsed(now));
        String token = generateToken();
        tokens.save(new PasswordResetToken(credential, hash(token), now.plus(30, ChronoUnit.MINUTES)));
        try {
            emailService.send(email, token);
        } catch (EmailDeliveryException exception) {
            // Keep the public response identical for existing and unknown addresses.
            log.warn("Password reset email delivery failed for a registered account");
        }
    }

    @Transactional
    public void resetPassword(String rawToken, String newPassword) {
        PasswordResetToken token = tokens.findByTokenHash(hash(rawToken))
                .orElseThrow(() -> new InvalidVerificationTokenException("Invalid or expired password reset link"));
        Instant now = Instant.now();
        if (!token.isValidAt(now)) {
            throw new InvalidVerificationTokenException("Invalid or expired password reset link");
        }
        LocalCredential credential = token.getCredential();
        credential.changePassword(encoder.encode(newPassword));
        tokens.findAllByCredential(credential).forEach(existing -> existing.markAsUsed(now));
    }

    @Transactional
    public void changePassword(UUID userId, String currentPassword, String newPassword) {
        LocalCredential credential = credentials.findByUserId(userId)
                .orElseThrow(() -> new InvalidCredentialsException("This account does not have a local password"));
        if (!encoder.matches(currentPassword, credential.getPasswordHash())) {
            throw new InvalidCredentialsException("Current password is incorrect");
        }
        credential.changePassword(encoder.encode(newPassword));
        Instant now = Instant.now();
        tokens.findAllByCredential(credential).forEach(token -> token.markAsUsed(now));
    }

    private String generateToken() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private String hash(String value) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 algorithm is unavailable", e);
        }
    }
}
