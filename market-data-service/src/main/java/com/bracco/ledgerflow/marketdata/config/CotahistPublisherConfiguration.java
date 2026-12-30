package com.bracco.ledgerflow.marketdata.config;

import com.google.cloud.pubsub.v1.Publisher;
import com.google.pubsub.v1.ProjectTopicName;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.io.IOException;

@Configuration
@ConditionalOnExpression("'\${app.market-data.cotahist.async-enabled:false}' == 'true' and '\${app.market-data.cotahist.worker-enabled:false}' != 'true'")
public class CotahistPublisherConfiguration {

    @Bean(destroyMethod = "shutdown")
    Publisher cotahistPublisher(
            @Value("\${app.market-data.cotahist.project-id}") String projectId,
            @Value("\${app.market-data.cotahist.topic-id}") String topicId) throws IOException {
        if (topicId == null || topicId.isBlank()) {
            throw new IllegalStateException("MARKET_DATA_COTAHIST_TOPIC must be configured");
        }
        return Publisher.newBuilder(ProjectTopicName.of(projectId, topicId)).build();
    }
}
