CREATE TABLE market_data_providers (
    code VARCHAR(50) PRIMARY KEY,
    display_name VARCHAR(150) NOT NULL,
    base_url VARCHAR(500),
    access_model VARCHAR(40) NOT NULL,
    enabled BOOLEAN NOT NULL DEFAULT FALSE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE market_data_instruments (
    id UUID PRIMARY KEY,
    canonical_key VARCHAR(200) NOT NULL UNIQUE,
    instrument_type VARCHAR(50) NOT NULL,
    name VARCHAR(250) NOT NULL,
    currency CHAR(3) NOT NULL,
    isin CHAR(12),
    status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT ck_market_data_instruments_currency CHECK (currency ~ '^[A-Z]{3}$'),
    CONSTRAINT ck_market_data_instruments_status CHECK (status IN ('ACTIVE', 'INACTIVE'))
);

CREATE TABLE market_data_instrument_identifiers (
    id UUID PRIMARY KEY,
    instrument_id UUID NOT NULL REFERENCES market_data_instruments(id),
    provider_code VARCHAR(50) NOT NULL REFERENCES market_data_providers(code),
    identifier_type VARCHAR(40) NOT NULL,
    external_identifier VARCHAR(200) NOT NULL,
    valid_from DATE,
    valid_to DATE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uq_market_data_external_identifier
        UNIQUE (provider_code, identifier_type, external_identifier),
    CONSTRAINT ck_market_data_identifier_validity
        CHECK (valid_to IS NULL OR valid_from IS NULL OR valid_to >= valid_from)
);

CREATE INDEX ix_market_data_identifiers_instrument
    ON market_data_instrument_identifiers (instrument_id, provider_code);

CREATE TABLE market_prices (
    id UUID PRIMARY KEY,
    instrument_id UUID NOT NULL REFERENCES market_data_instruments(id),
    provider_code VARCHAR(50) NOT NULL REFERENCES market_data_providers(code),
    source_record_key VARCHAR(250) NOT NULL,
    provider_reference VARCHAR(250),
    price NUMERIC(24, 10) NOT NULL,
    currency CHAR(3) NOT NULL,
    price_type VARCHAR(40) NOT NULL,
    methodology VARCHAR(500),
    effective_at TIMESTAMPTZ NOT NULL,
    observed_at TIMESTAMPTZ NOT NULL,
    recorded_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uq_market_price_source_record UNIQUE (provider_code, source_record_key),
    CONSTRAINT ck_market_prices_positive CHECK (price > 0),
    CONSTRAINT ck_market_prices_currency CHECK (currency ~ '^[A-Z]{3}$')
);

CREATE INDEX ix_market_prices_instrument_effective
    ON market_prices (instrument_id, effective_at DESC, recorded_at DESC);

CREATE INDEX ix_market_prices_provider_effective
    ON market_prices (provider_code, effective_at DESC);

CREATE TABLE market_data_import_runs (
    id UUID PRIMARY KEY,
    provider_code VARCHAR(50) NOT NULL REFERENCES market_data_providers(code),
    import_type VARCHAR(60) NOT NULL,
    status VARCHAR(30) NOT NULL,
    started_at TIMESTAMPTZ NOT NULL,
    finished_at TIMESTAMPTZ,
    records_received BIGINT NOT NULL DEFAULT 0,
    records_inserted BIGINT NOT NULL DEFAULT 0,
    records_updated BIGINT NOT NULL DEFAULT 0,
    records_skipped BIGINT NOT NULL DEFAULT 0,
    records_failed BIGINT NOT NULL DEFAULT 0,
    error_summary VARCHAR(2000),
    parameters JSONB NOT NULL DEFAULT '{}'::jsonb,
    requested_by VARCHAR(150),
    CONSTRAINT ck_market_data_import_status
        CHECK (status IN ('RUNNING', 'SUCCEEDED', 'PARTIAL', 'FAILED', 'CANCELLED'))
);

CREATE INDEX ix_market_data_import_runs_provider_started
    ON market_data_import_runs (provider_code, started_at DESC);

CREATE INDEX ix_market_data_import_runs_status_started
    ON market_data_import_runs (status, started_at DESC);
