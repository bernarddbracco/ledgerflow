package com.bracco.ledgerflow.outbox;

import static org.assertj.core.api.Assertions.assertThat;

import com.bracco.ledgerflow.instrument.MarketPriceProjectionService;
import com.bracco.ledgerflow.portfolio.InvestmentPositionProjectionService;
import com.bracco.ledgerflow.referenceindex.EconomicIndicatorProjectionService;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.observation.ObservationRegistry;
import org.apache.kafka.clients.admin.Admin;
import org.apache.kafka.clients.admin.AdminClientConfig;
import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.apache.kafka.common.serialization.StringSerializer;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.kafka.core.DefaultKafkaConsumerFactory;
import org.springframework.kafka.core.DefaultKafkaProducerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.listener.ContainerProperties;
import org.springframework.kafka.listener.KafkaMessageListenerContainer;
import org.springframework.kafka.listener.MessageListener;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.kafka.KafkaContainer;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.json.JsonMapper;

@Testcontainers
@SpringBootTest(properties = {
        "app.kafka.enabled=false", "app.kafka.consumer.enabled=false", "app.outbox.publisher.enabled=false"
})
class KafkaOutboxRecoveryIntegrationTest {

    @Container
    @ServiceConnection
    static final PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17-alpine");

    @Container
    static final KafkaContainer kafka = new KafkaContainer("apache/kafka-native:3.8.0");

    @Autowired OutboxEventRepository events;
    @Autowired ProcessedDomainEventRepository inbox;
    @Autowired ProcessedDomainEventService processed;
    @Autowired InvestmentPositionProjectionService positions;
    @Autowired MarketPriceProjectionService prices;
    @Autowired EconomicIndicatorProjectionService indicatorProjection;
    @Autowired UnmatchedMarketPriceEventService unmatchedMarketPriceEventService;
    @Autowired JsonMapper json;
    @Autowired TransactionTemplate transactions;
    @Autowired JdbcTemplate jdbc;
    @Autowired ObservationRegistry observationRegistry;
    @Autowired MeterRegistry meterRegistry;

    @Test
    void retriesAfterARealConnectionFailureAndDeduplicatesKafkaDeliveries() throws Exception {
        UUID id = UUID.randomUUID();
        String topic = "ledgerflow.recovery." + id;
        String payload = """
                {"eventId":"%s","eventType":"test.recovery","aggregateId":"%s"}
                """.formatted(id, id).trim();

        try (Admin admin = Admin.create(Map.of(AdminClientConfig.BOOTSTRAP_SERVERS_CONFIG,
                kafka.getBootstrapServers()))) {
            admin.createTopics(List.of(new NewTopic(topic, 1, (short) 1))).all().get(30, TimeUnit.SECONDS);
        }

        Map<String, Object> producerConfig = new HashMap<>();
        producerConfig.put(ProducerConfig.KEY_SERIALIZER_CLASS_CONFIG, StringSerializer.class);
        producerConfig.put(ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG, StringSerializer.class);
        producerConfig.put(ProducerConfig.MAX_BLOCK_MS_CONFIG, 2_000);
        producerConfig.put(ProducerConfig.REQUEST_TIMEOUT_MS_CONFIG, 1_000);
        producerConfig.put(ProducerConfig.DELIVERY_TIMEOUT_MS_CONFIG, 5_000);

        var handler = new DomainEventKafkaConsumer(json, processed, positions, prices, indicatorProjection, unmatchedMarketPriceEventService);
        var delivered = new CountDownLatch(2);
        Map<String, Object> consumerConfig = Map.of(
                ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, kafka.getBootstrapServers(),
                ConsumerConfig.GROUP_ID_CONFIG, "recovery-" + id,
                ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class,
                ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class,
                ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest",
                ConsumerConfig.ENABLE_AUTO_COMMIT_CONFIG, false);
        var containerProperties = new ContainerProperties(topic);
        containerProperties.setAckMode(ContainerProperties.AckMode.RECORD);
        containerProperties.setMessageListener((MessageListener<String, String>) record -> {
            handler.consume(record.value());
            delivered.countDown();
        });
        var listener = new KafkaMessageListenerContainer<>(
                new DefaultKafkaConsumerFactory<String, String>(consumerConfig), containerProperties);

        // Reserve a local port with no broker to make the first real send fail predictably.
        try (ServerSocket unavailable = new ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"))) {
            producerConfig.put(ProducerConfig.BOOTSTRAP_SERVERS_CONFIG,
                    "127.0.0.1:" + unavailable.getLocalPort());
            var factory = new DefaultKafkaProducerFactory<String, String>(producerConfig);
            var template = new KafkaTemplate<>(factory);
            var publisher = new OutboxPublisherService(events, template, topic, observationRegistry, meterRegistry);
            events.saveAndFlush(new OutboxEvent(id, "test", id.toString(), "test.recovery",
                    1, payload, Instant.now().minusSeconds(10)));
            try {
                Instant attemptStarted = Instant.now();
                int initial = transactions.execute(status -> publisher.publishBatch());
                assertThat(initial).isZero();
                var failed = events.findById(id).orElseThrow();
                assertThat(failed.getPublishedAt()).isNull();
                assertThat(failed.getAttempts()).isEqualTo(1);
                assertThat(failed.getNextAttemptAt()).isAfter(attemptStarted);
                jdbc.update("update outbox_events set next_attempt_at = now() + interval '1 minute' where id = ?", id);
                int beforeRetry = transactions.execute(status -> publisher.publishBatch());
                assertThat(beforeRetry).isZero();

                factory.reset();
                factory.updateConfigs(Map.of(ProducerConfig.BOOTSTRAP_SERVERS_CONFIG, kafka.getBootstrapServers()));
                jdbc.update("update outbox_events set next_attempt_at = now() - interval '1 second' where id = ?", id);
                int retried = transactions.execute(status -> publisher.publishBatch());
                assertThat(retried).isEqualTo(1);
                assertThat(events.findById(id).orElseThrow().getPublishedAt()).isNotNull();

                // Simulate a duplicate delivery after a broker acknowledgement.
                template.send(topic, id.toString(), payload).get(15, TimeUnit.SECONDS);
                listener.start();
                assertThat(delivered.await(30, TimeUnit.SECONDS)).isTrue();
                assertThat(inbox.findById(id).orElseThrow().getPayload()).isEqualTo(payload);
                assertThat(inbox.count()).isEqualTo(1);
            } finally {
                listener.stop();
                factory.destroy();
                events.deleteById(id);
            }
        }
    }
}
