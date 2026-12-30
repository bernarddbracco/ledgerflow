package com.bracco.ledgerflow.marketdata.config;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.kafka.core.KafkaTemplate;

class MarketDataKafkaConfigurationTest {

    @Test
    void createsKafkaTemplateWhenOutboxPublishingIsEnabled() {
        new ApplicationContextRunner()
                .withUserConfiguration(MarketDataKafkaConfiguration.class)
                .withPropertyValues(
                        "app.kafka.enabled=true",
                        "spring.kafka.bootstrap-servers=localhost:9092")
                .run(context -> assertThat(context).hasSingleBean(KafkaTemplate.class));
    }

    @Test
    void doesNotCreateKafkaTemplateWhenOutboxPublishingIsDisabled() {
        new ApplicationContextRunner()
                .withUserConfiguration(MarketDataKafkaConfiguration.class)
                .withPropertyValues("app.kafka.enabled=false")
                .run(context -> assertThat(context).doesNotHaveBean(KafkaTemplate.class));
    }
}
