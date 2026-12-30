package com.bracco.ledgerflow.outbox;

import com.bracco.ledgerflow.instrument.UnmappedMarketDataInstrumentException;
import java.util.Collection;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * Attempts safe replay after an instrument and its identifiers have been committed.
 * Each event is replayed in its own transaction so one bad mapping cannot block the others.
 */
@Service
public class UnmatchedMarketPriceEventReplayCoordinator {

    private static final Logger log = LoggerFactory.getLogger(UnmatchedMarketPriceEventReplayCoordinator.class);
    private final UnmatchedMarketPriceEventService events;

    public UnmatchedMarketPriceEventReplayCoordinator(UnmatchedMarketPriceEventService events) {
        this.events = events;
    }

    public void replayForIdentifiers(Collection<String> identifiers) {
        for (var eventId : events.findWaitingEventIdsForIdentifiers(identifiers)) {
            try {
                events.replay(eventId, false);
                log.info("Automatically replayed unmatched market-price event {}", eventId);
            } catch (UnmappedMarketDataInstrumentException exception) {
                events.markNeedsReview(eventId, exception.getReasonCode());
                log.warn("Market-price event {} requires identifier review: {}", eventId, exception.getReasonCode());
            } catch (RuntimeException exception) {
                // Keep transient failures pending; the user can retry from the import center.
                log.warn("Automatic replay failed for unmatched market-price event {}; it remains pending",
                        eventId, exception);
            }
        }
    }
}
