package com.bracco.ledgerflow.marketdata.config;

import com.google.cloud.pubsub.v1.Publisher;
import com.google.cloud.storage.Storage;
import com.google.cloud.storage.StorageOptions;
import com.google.pubsub.v1.ProjectTopicName;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.io.IOException;

@Configuration
@ConditionalOnProperty(prefix = "app.market-data.cotahist", name = "async-enabled", havingValue = "true")
public class CotahistCloudConfiguration {

    @Bean
    Storage cotahistStorage() {
        return StorageOptions.getDefaultInstance().getService();
    }

    @Bean(destroyMethod = "shutdown")
    Publisher cotahistPublisher(
            @Value("${app.market-data.cotahist.project-id}") String projectId,
            @Value("${app.market-data.cotahist.topic-id}") String topicId) throws IOException {
        return Publisher.newBuilder(ProjectTopicName.of(projectId, topicId)).build();
    }
}
