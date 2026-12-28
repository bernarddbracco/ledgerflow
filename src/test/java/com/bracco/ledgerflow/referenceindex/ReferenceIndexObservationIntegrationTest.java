package com.bracco.ledgerflow.referenceindex;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.bracco.ledgerflow.referenceindex.dto.CreateReferenceIndexObservationRequest;
import com.bracco.ledgerflow.user.User;
import com.bracco.ledgerflow.user.UserRepository;
import java.math.BigDecimal;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.web.server.ResponseStatusException;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

@Testcontainers
@SpringBootTest(properties = {"app.kafka.enabled=false", "app.outbox.publisher.enabled=false",
        "spring.liquibase.enabled=true", "spring.jpa.hibernate.ddl-auto=validate"})
class ReferenceIndexObservationIntegrationTest {
    @Container
    @ServiceConnection
    static final PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17-alpine");

    @Autowired ReferenceIndexService indices;
    @Autowired UserRepository users;

    @Test
    void manualValuesAreIndependentAndImportedValuesRemainShared() {
        var first = users.saveAndFlush(new User("First", null)).getId();
        var second = users.saveAndFlush(new User("Second", null)).getId();
        var index = indices.list().stream().filter(item -> item.code().equals("CDI")).findFirst().orElseThrow().id();
        var date = LocalDate.of(2026, 1, 5);
        var official = new CreateReferenceIndexObservationRequest(date, date, new BigDecimal("0.13"), null, "BCB");
        var personal = new CreateReferenceIndexObservationRequest(date, date, new BigDecimal("0.14"), null, "BCB");
        var other = new CreateReferenceIndexObservationRequest(date, date, new BigDecimal("0.15"), null, "Manual");

        indices.importObservation(index, official);
        var firstValue = indices.addObservation(index, first, personal);
        var secondValue = indices.addObservation(index, second, other);
        assertThat(firstValue.origin()).isEqualTo("MANUAL");
        assertThat(indices.observations(index, first)).extracting(item -> item.origin())
                .containsExactlyInAnyOrder("MANUAL", "IMPORTED");
        assertThat(indices.observations(index, second)).extracting(item -> item.id())
                .contains(secondValue.id()).doesNotContain(firstValue.id());

        var replacement = indices.addObservation(index, first, other);
        assertThat(replacement.id()).isEqualTo(firstValue.id());
        var updated = indices.updateObservation(index, first, firstValue.id(), personal);
        assertThat(updated.value()).isEqualByComparingTo("0.14");
        var imported = indices.observations(index, first).stream()
                .filter(item -> item.origin().equals("IMPORTED")).findFirst().orElseThrow();
        assertThatThrownBy(() -> indices.updateObservation(index, first, imported.id(), personal))
                .isInstanceOf(ResponseStatusException.class);
        assertThatThrownBy(() -> indices.deleteObservation(index, first, imported.id()))
                .isInstanceOf(ResponseStatusException.class);
        assertThatThrownBy(() -> indices.deleteObservation(index, first, secondValue.id()))
                .isInstanceOf(ResponseStatusException.class);
        indices.deleteObservation(index, first, firstValue.id());
        assertThat(indices.observations(index, first)).extracting(item -> item.origin()).containsExactly("IMPORTED");
        assertThat(indices.observations(index, second)).extracting(item -> item.id()).contains(secondValue.id());
    }
}
