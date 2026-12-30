CREATE TABLE market_data_indicators (
    id UUID PRIMARY KEY,
    canonical_code VARCHAR(100) NOT NULL UNIQUE,
    name VARCHAR(200) NOT NULL,
    unit VARCHAR(40) NOT NULL,
    periodicity VARCHAR(30) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE market_data_indicator_provider_series (
    id UUID PRIMARY KEY,
    indicator_id UUID NOT NULL REFERENCES market_data_indicators(id),
    provider_code VARCHAR(50) NOT NULL REFERENCES market_data_providers(code),
    external_series_code VARCHAR(150) NOT NULL,
    valid_from DATE,
    valid_to DATE,
    CONSTRAINT uq_market_indicator_provider_series
        UNIQUE (provider_code, external_series_code),
    CONSTRAINT ck_market_indicator_series_validity
        CHECK (valid_to IS NULL OR valid_from IS NULL OR valid_to >= valid_from)
);

CREATE INDEX ix_market_indicator_provider_series_indicator
    ON market_data_indicator_provider_series (indicator_id, provider_code);

CREATE TABLE market_data_indicator_observations (
    id UUID PRIMARY KEY,
    indicator_id UUID NOT NULL REFERENCES market_data_indicators(id),
    provider_code VARCHAR(50) NOT NULL REFERENCES market_data_providers(code),
    source_record_key VARCHAR(250) NOT NULL,
    provider_reference VARCHAR(250),
    reference_date DATE NOT NULL,
    value NUMERIC(24, 12) NOT NULL,
    unit VARCHAR(40) NOT NULL,
    methodology VARCHAR(500),
    observed_at TIMESTAMPTZ NOT NULL,
    recorded_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uq_market_indicator_source_record
        UNIQUE (provider_code, source_record_key)
);

CREATE INDEX ix_market_indicator_observations_date
    ON market_data_indicator_observations (indicator_id, reference_date DESC, recorded_at DESC);

CREATE TABLE market_data_outbox_events (
    id UUID PRIMARY KEY,
    aggregate_type VARCHAR(100) NOT NULL,
    aggregate_id VARCHAR(100) NOT NULL,
    event_type VARCHAR(150) NOT NULL,
    schema_version INTEGER NOT NULL,
    payload TEXT NOT NULL,
    occurred_at TIMESTAMPTZ NOT NULL,
    published_at TIMESTAMPTZ,
    attempts INTEGER NOT NULL DEFAULT 0,
    next_attempt_at TIMESTAMPTZ NOT NULL,
    last_error VARCHAR(1000)
);

CREATE INDEX ix_market_data_outbox_pending
    ON market_data_outbox_events (next_attempt_at, occurred_at)
    WHERE published_at IS NULL;
