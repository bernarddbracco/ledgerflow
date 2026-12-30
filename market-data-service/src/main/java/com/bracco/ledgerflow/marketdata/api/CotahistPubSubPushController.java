package com.bracco.ledgerflow.marketdata.api;

import com.bracco.ledgerflow.marketdata.provider.b3.CotahistImportEvent;
import com.bracco.ledgerflow.marketdata.provider.b3.CotahistImportWorker;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Base64;

@RestController
@RequestMapping("/api/internal/pubsub/cotahist")
@ConditionalOnExpression("'${app.market-data.cotahist.async-enabled:false}' == 'true' and '${app.market-data.cotahist.worker-enabled:false}' == 'true'")
public class CotahistPubSubPushController {

    private static final Logger log = LoggerFactory.getLogger(CotahistPubSubPushController.class);

    private final CotahistImportWorker worker;
    private final ObjectMapper objectMapper;

    public CotahistPubSubPushController(CotahistImportWorker worker, ObjectMapper objectMapper) {
        this.worker = worker;
        this.objectMapper = objectMapper;
    }

    @PostMapping
    public ResponseEntity<Void> receive(@RequestBody JsonNode envelope) {
        try {
            worker.process(decode(envelope));
            return ResponseEntity.noContent().build();
        } catch (IllegalArgumentException exception) {
            log.warn("Rejected invalid COTAHIST Pub/Sub event: {}", exception.getMessage());
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).build();
        } catch (Exception exception) {
            log.warn("COTAHIST Pub/Sub delivery will be retried", exception);
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).build();
        }
    }

    @PostMapping("/dead-letter")
    public ResponseEntity<Void> receiveDeadLetter(@RequestBody JsonNode envelope) {
        try {
            worker.failFromDeadLetter(decode(envelope));
        } catch (Exception exception) {
            // A malformed dead-letter message must not create an infinite retry loop.
            log.error("Unable to reconcile malformed COTAHIST dead-letter message", exception);
        }
        return ResponseEntity.noContent().build();
    }

    private CotahistImportEvent decode(JsonNode envelope) throws Exception {
        String encoded = envelope.path("message").path("data").asText();
        if (encoded == null || encoded.isBlank()) {
            throw new IllegalArgumentException("Pub/Sub push envelope has no message.data");
        }
        byte[] json = Base64.getDecoder().decode(encoded);
        return objectMapper.readValue(json, CotahistImportEvent.class);
    }
}
