package com.bracco.ledgerflow.outbox;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;

class OutboxObservabilityConfigurationTest {

    @Test
    void exposesPendingOutboxEventCountAsGauge() {
        OutboxEventRepository repository = mock(OutboxEventRepository.class);
        when(repository.countByPublishedAtIsNull()).thenReturn(7L);

        SimpleMeterRegistry registry = new SimpleMeterRegistry();
        new OutboxObservabilityConfiguration().outboxMetrics(repository).bindTo(registry);

        assertThat(registry.get("ledgerflow.outbox.pending").gauge().value()).isEqualTo(7.0);
    }
}
