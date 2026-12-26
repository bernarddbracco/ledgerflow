package com.bracco.ledgerflow.user;

import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class CurrentUserService {

    private static final String GOOGLE_PROVIDER = "google";

    private final UserRepository userRepository;
    private final UserIdentityRepository identityRepository;

    public CurrentUserService(
            UserRepository userRepository,
            UserIdentityRepository identityRepository) {

        this.userRepository = userRepository;
        this.identityRepository = identityRepository;
    }

    /**
     * Resolves the application user represented by the authenticated principal.
     * Google OIDC users keep the existing identity lookup/creation flow, while
     * local email/password users are resolved by the UUID stored in their principal.
     */
    @Transactional
    public User getAuthenticatedUser(Object principal) {

        if (principal instanceof OidcUser oidcUser) {
            return getOrCreateUser(oidcUser);
        }

        if (principal instanceof LedgerFlowUserDetails localUser) {
            return userRepository.findById(localUser.getUserId())
                    .orElseThrow(() -> new UsernameNotFoundException(
                            "Authenticated LedgerFlow user no longer exists"));
        }

        throw new IllegalArgumentException(
                "Unsupported authenticated user principal");
    }

    @Transactional
    public User getOrCreateUser(OidcUser oidcUser) {

        if (oidcUser == null
                || oidcUser.getIssuer() == null
                || oidcUser.getSubject() == null) {

            throw new IllegalArgumentException(
                    "Authenticated Google user is required");
        }

        String issuer = oidcUser.getIssuer().toString();
        String subject = oidcUser.getSubject();
        String email = oidcUser.getEmail();
        String name = oidcUser.getFullName();
        String pictureUrl = oidcUser.getClaimAsString("picture");

        Boolean emailVerified =
                oidcUser.getClaimAsBoolean("email_verified");

        if (email == null || email.isBlank()) {
            throw new IllegalArgumentException(
                    "Google account email is required");
        }

        if (!Boolean.TRUE.equals(emailVerified)) {
            throw new IllegalArgumentException(
                    "Verified Google email is required");
        }

        final String displayName =
                (name == null || name.isBlank()) ? email : name;

        return identityRepository
                .findByProviderAndIssuerAndSubject(
                        GOOGLE_PROVIDER,
                        issuer,
                        subject)
                .map(identity -> {
                    User user = identity.getUser();
                    user.updateProfile(displayName, pictureUrl);
                    return user;
                })
                .orElseGet(() -> {

                    User user = userRepository.save(
                            new User(displayName, pictureUrl)
                    );

                    UserIdentity identity = new UserIdentity(
                            user,
                            GOOGLE_PROVIDER,
                            issuer,
                            subject,
                            email,
                            true
                    );

                    identityRepository.save(identity);

                    return user;
                });
    }
}
