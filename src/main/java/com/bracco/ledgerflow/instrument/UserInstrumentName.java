package com.bracco.ledgerflow.instrument;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "user_instrument_names")
public class UserInstrumentName {
    @Id private UUID id;
    @Column(name = "user_id", nullable = false) private UUID userId;
    @Column(name = "instrument_id", nullable = false) private UUID instrumentId;
    @Column(name = "personal_name", nullable = false, length = 150) private String personalName;
    @Column(name = "created_at", nullable = false) private Instant createdAt;
    @Column(name = "updated_at", nullable = false) private Instant updatedAt;

    protected UserInstrumentName() {}
    public UUID getUserId() { return userId; }
    public UUID getInstrumentId() { return instrumentId; }
    public String getPersonalName() { return personalName; }
}
