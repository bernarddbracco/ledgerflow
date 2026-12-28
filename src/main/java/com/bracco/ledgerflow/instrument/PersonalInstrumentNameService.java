package com.bracco.ledgerflow.instrument;

import java.time.Instant;
import java.util.Collection;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class PersonalInstrumentNameService {
    private final UserInstrumentNameRepository names;

    public PersonalInstrumentNameService(UserInstrumentNameRepository names) {
        this.names = names;
    }

    @Transactional(readOnly = true)
    public Map<UUID, String> forInstruments(UUID userId, Collection<UUID> instrumentIds) {
        if (instrumentIds.isEmpty()) return Map.of();
        return names.findAllByUserIdAndInstrumentIdIn(userId, instrumentIds).stream()
                .collect(Collectors.toMap(UserInstrumentName::getInstrumentId, UserInstrumentName::getPersonalName));
    }

    @Transactional(readOnly = true)
    public java.util.Optional<String> get(UUID userId, UUID instrumentId) {
        return names.findByUserIdAndInstrumentId(userId, instrumentId).map(UserInstrumentName::getPersonalName);
    }

    @Transactional(readOnly = true)
    public java.util.List<UUID> matchingIds(UUID userId, String query) {
        return names.findAllByUserIdAndPersonalNameContainingIgnoreCase(userId, query).stream()
                .map(UserInstrumentName::getInstrumentId).toList();
    }

    @Transactional
    public String set(UUID userId, UUID instrumentId, String name) {
        if (name == null || name.isBlank() || name.trim().length() > 150) {
            throw new IllegalArgumentException("Personal name must contain 1 to 150 characters");
        }
        String normalized = name.trim();
        names.upsert(UUID.randomUUID(), userId, instrumentId, normalized, Instant.now());
        return normalized;
    }

    @Transactional
    public void remove(UUID userId, UUID instrumentId) {
        names.findByUserIdAndInstrumentId(userId, instrumentId).ifPresent(names::delete);
    }
}
