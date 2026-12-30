package com.bracco.ledgerflow.marketdata.provider.b3;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.google.cloud.pubsub.v1.Publisher;
import com.google.protobuf.ByteString;
import com.google.pubsub.v1.PubsubMessage;
import org.springframework.stereotype.Service;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;

import java.util.concurrent.TimeUnit;

@Service
@ConditionalOnExpression("'${app.market-data.cotahist.async-enabled:false}' == 'true' and '${app.market-data.cotahist.worker-enabled:false}' != 'true'")
public class CotahistPubSubPublisher {

    private final Publisher publisher;
    private final ObjectMapper objectMapper;

    public CotahistPubSubPublisher(Publisher publisher, ObjectMapper objectMapper) {
        this.publisher = publisher;
        this.objectMapper = objectMapper;
    }

    public void publish(CotahistImportEvent event) {
        try {
            String payload = objectMapper.writeValueAsString(event);
            PubsubMessage message = PubsubMessage.newBuilder()
                    .setData(ByteString.copyFromUtf8(payload))
                    .setOrderingKey(event.importRunId())
                    .build();
            publisher.publish(message).get(30, TimeUnit.SECONDS);
        } catch (Exception exception) {
            throw new IllegalStateException("Unable to dispatch COTAHIST import to Pub/Sub", exception);
        }
    }
}
