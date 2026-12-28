package com.bracco.ledgerflow.instrument;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface UserInstrumentNameRepository extends JpaRepository<UserInstrumentName, UUID> {
    Optional<UserInstrumentName> findByUserIdAndInstrumentId(UUID userId, UUID instrumentId);
    List<UserInstrumentName> findAllByUserIdAndInstrumentIdIn(UUID userId, Collection<UUID> instrumentIds);
    List<UserInstrumentName> findAllByUserIdAndPersonalNameContainingIgnoreCase(UUID userId, String name);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(value = """
            insert into user_instrument_names (id, user_id, instrument_id, personal_name, created_at, updated_at)
            values (:id, :userId, :instrumentId, :name, :now, :now)
            on conflict (user_id, instrument_id) do update
            set personal_name = excluded.personal_name, updated_at = excluded.updated_at
            """, nativeQuery = true)
    void upsert(@Param("id") UUID id, @Param("userId") UUID userId,
            @Param("instrumentId") UUID instrumentId, @Param("name") String name, @Param("now") Instant now);
}
