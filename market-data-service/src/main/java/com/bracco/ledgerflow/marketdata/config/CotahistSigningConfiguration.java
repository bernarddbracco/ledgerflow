package com.bracco.ledgerflow.marketdata.config;

import com.bracco.ledgerflow.marketdata.provider.b3.IamCredentialsUrlSigner;
import com.google.auth.ServiceAccountSigner;
import com.google.cloud.iam.credentials.v1.IamCredentialsClient;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.io.IOException;

@Configuration
@ConditionalOnExpression("'\${app.market-data.cotahist.async-enabled:false}' == 'true' and '\${app.market-data.cotahist.worker-enabled:false}' != 'true'")
public class CotahistSigningConfiguration {

    @Bean(destroyMethod = "close")
    IamCredentialsClient cotahistIamCredentialsClient() throws IOException {
        return IamCredentialsClient.create();
    }

    @Bean
    ServiceAccountSigner cotahistUrlSigner(
            IamCredentialsClient client,
            @Value("\${app.market-data.cotahist.signer-service-account}") String signerServiceAccount) {
        if (signerServiceAccount == null || signerServiceAccount.isBlank()) {
            throw new IllegalStateException("MARKET_DATA_COTAHIST_SIGNER_SERVICE_ACCOUNT must be configured");
        }
        return new IamCredentialsUrlSigner(client, signerServiceAccount);
    }
}
