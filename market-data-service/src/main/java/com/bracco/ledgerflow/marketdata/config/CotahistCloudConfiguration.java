package com.bracco.ledgerflow.marketdata.config;

import com.google.cloud.storage.Storage;
import com.google.cloud.storage.StorageOptions;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
@ConditionalOnProperty(prefix = "app.market-data.cotahist", name = "async-enabled", havingValue = "true")
public class CotahistCloudConfiguration {

    @Bean
    Storage cotahistStorage() {
        return StorageOptions.getDefaultInstance().getService();
    }
}
