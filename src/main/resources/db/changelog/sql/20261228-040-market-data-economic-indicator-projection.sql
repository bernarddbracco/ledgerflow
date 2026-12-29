CREATE TABLE public.market_data_indicator_observations (
    id UUID PRIMARY KEY,
    canonical_code VARCHAR(100) NOT NULL,
    indicator_name VARCHAR(200) NOT NULL,
    provider_code VARCHAR(50) NOT NULL,
    source_record_key VARCHAR(250) NOT NULL,
    reference_date DATE NOT NULL,
    value NUMERIC(24, 12) NOT NULL,
    unit VARCHAR(40) NOT NULL,
    observed_at TIMESTAMPTZ NOT NULL,
    recorded_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uk_market_data_indicator_source_record UNIQUE (provider_code, source_record_key)
);

CREATE INDEX idx_market_data_indicator_observations_lookup
    ON public.market_data_indicator_observations (canonical_code, reference_date DESC);
