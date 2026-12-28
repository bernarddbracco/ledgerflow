package com.bracco.ledgerflow.user;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class ProfileController {
    private final CurrentUserService currentUser;

    public ProfileController(CurrentUserService currentUser) {
        this.currentUser = currentUser;
    }

    @GetMapping("/api/auth/profile")
    public Profile profile(@AuthenticationPrincipal Object principal) {
        User user = currentUser.getAuthenticatedUser(principal);
        String email = principal instanceof LedgerFlowUserDetails local ? local.getUsername()
                : principal instanceof OidcUser google ? google.getEmail() : null;
        return new Profile(user.getName(), email);
    }

    public record Profile(String name, String email) {}
}
