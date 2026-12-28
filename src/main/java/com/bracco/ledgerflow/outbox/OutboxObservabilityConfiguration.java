package com.bracco.ledgerflow.outbox;

import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.binder.MeterBinder;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
public class OutboxObservabilityConfiguration {

    @Bean
    MeterBinder outboxMetrics(OutboxEventRepository repository) {
        return registry -> Gauge.builder(
                        "ledgerflow.outbox.pending",
                        repository,
                        OutboxEventRepository::countByPublishedAtIsNull)
                .description("Number of Outbox events that have not yet been published")
                .register(registry);
    }
}
