CREATE TABLE public.unmatched_market_price_events (
    event_id UUID PRIMARY KEY,
    event_type VARCHAR(150) NOT NULL,
    aggregate_id VARCHAR(100) NOT NULL,
    provider_code VARCHAR(100) NOT NULL,
    provider_identifier VARCHAR(255) NOT NULL,
    canonical_key VARCHAR(255),
    reason_code VARCHAR(80) NOT NULL,
    payload TEXT NOT NULL,
    status VARCHAR(30) NOT NULL DEFAULT 'WAITING_FOR_INSTRUMENT',
    delivery_count INTEGER NOT NULL DEFAULT 1,
    first_seen_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    last_seen_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    replayed_at TIMESTAMPTZ,
    CONSTRAINT ck_unmatched_market_price_status CHECK (
        status IN ('WAITING_FOR_INSTRUMENT', 'NEEDS_REVIEW', 'REPLAYED')
    ),
    CONSTRAINT ck_unmatched_market_price_delivery_count CHECK (delivery_count > 0)
);

CREATE INDEX idx_unmatched_market_price_status_seen
    ON public.unmatched_market_price_events (status, last_seen_at);

CREATE INDEX idx_unmatched_market_price_provider_identifier
    ON public.unmatched_market_price_events (provider_code, provider_identifier);
