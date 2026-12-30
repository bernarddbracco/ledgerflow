ALTER TABLE market_data_outbox_events
    ADD COLUMN claim_token UUID,
    ADD COLUMN claimed_until TIMESTAMPTZ;

CREATE INDEX ix_market_data_outbox_claimable
    ON market_data_outbox_events (next_attempt_at, claimed_until, occurred_at)
    WHERE published_at IS NULL;
