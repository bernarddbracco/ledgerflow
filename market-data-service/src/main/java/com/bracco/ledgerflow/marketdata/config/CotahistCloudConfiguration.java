package com.bracco.ledgerflow.marketdata.config;

import com.bracco.ledgerflow.marketdata.provider.b3.IamCredentialsUrlSigner;
import com.google.cloud.iam.credentials.v1.IamCredentialsClient;
import com.google.cloud.pubsub.v1.Publisher;
import com.google.cloud.storage.Storage;
import com.google.cloud.storage.StorageOptions;
import com.google.auth.ServiceAccountSigner;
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

    @Bean(destroyMethod = "close")
    IamCredentialsClient cotahistIamCredentialsClient() throws IOException {
        return IamCredentialsClient.create();
    }

    @Bean
    ServiceAccountSigner cotahistUrlSigner(
            IamCredentialsClient client,
            @Value("${app.market-data.cotahist.signer-service-account}") String signerServiceAccount) {
        if (signerServiceAccount == null || signerServiceAccount.isBlank()) {
            throw new IllegalStateException("MARKET_DATA_COTAHIST_SIGNER_SERVICE_ACCOUNT must be configured");
        }
        return new IamCredentialsUrlSigner(client, signerServiceAccount);
    }

    @Bean(destroyMethod = "shutdown")
    Publisher cotahistPublisher(
            @Value("${app.market-data.cotahist.project-id}") String projectId,
            @Value("${app.market-data.cotahist.topic-id}") String topicId) throws IOException {
        return Publisher.newBuilder(ProjectTopicName.of(projectId, topicId)).build();
    }
}
