package com.bracco.ledgerflow.user;

import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Locale;

@Service
public class LedgerFlowUserDetailsService implements UserDetailsService {

    private final LocalCredentialRepository credentialRepository;

    public LedgerFlowUserDetailsService(
            LocalCredentialRepository credentialRepository) {
        this.credentialRepository = credentialRepository;
    }

    @Override
    @Transactional(readOnly = true)
    public UserDetails loadUserByUsername(String email) {

        String normalizedEmail = email.trim().toLowerCase(Locale.ROOT);

        LocalCredential credential = credentialRepository
                .findByEmail(normalizedEmail)
                .orElseThrow(() -> new UsernameNotFoundException(
                        "Invalid email or password"));

        return new LedgerFlowUserDetails(
                credential.getUser().getId(),
                credential.getEmail(),
                credential.getPasswordHash(),
                credential.isEmailVerified()
        );
    }
}