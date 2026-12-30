-- Versioned fund terms: each rule keeps its own validity interval and source evidence.
CREATE TABLE fund_rules (
    id UUID PRIMARY KEY,
    instrument_id UUID NOT NULL REFERENCES investment_instruments(id),
    rule_code VARCHAR(80) NOT NULL,
    value_numeric NUMERIC(24, 8),
    value_text VARCHAR(2000),
    unit VARCHAR(30) NOT NULL,
    effective_from DATE NOT NULL,
    effective_to DATE,
    is_essential BOOLEAN NOT NULL DEFAULT FALSE,
    source_type VARCHAR(40) NOT NULL DEFAULT 'MANUAL',
    source_document_url VARCHAR(1500),
    source_document_sha256 CHAR(64),
    source_page INTEGER,
    evidence_text VARCHAR(4000),
    extraction_method VARCHAR(30) NOT NULL DEFAULT 'MANUAL',
    confidence NUMERIC(5, 4),
    review_status VARCHAR(30) NOT NULL DEFAULT 'PENDING_REVIEW',
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT ck_fund_rules_validity CHECK (effective_to IS NULL OR effective_to >= effective_from),
    CONSTRAINT ck_fund_rules_value CHECK (value_numeric IS NOT NULL OR value_text IS NOT NULL),
    CONSTRAINT ck_fund_rules_unit CHECK (unit IN ('BUSINESS_DAYS', 'CALENDAR_DAYS', 'PERCENTAGE', 'CURRENCY', 'AMOUNT', 'TEXT', 'BOOLEAN', 'MONTHS')),
    CONSTRAINT ck_fund_rules_source_type CHECK (source_type IN ('CVM_REGULATION', 'CVM_PROSPECTUS', 'CVM_FORM', 'MANUAL', 'OTHER')),
    CONSTRAINT ck_fund_rules_extraction_method CHECK (extraction_method IN ('JAVA_RULE', 'PDF_TEXT', 'OCR', 'MANUAL')),
    CONSTRAINT ck_fund_rules_review_status CHECK (review_status IN ('PENDING_REVIEW', 'CONFIRMED', 'REJECTED')),
    CONSTRAINT ck_fund_rules_confidence CHECK (confidence IS NULL OR (confidence >= 0 AND confidence <= 1)),
    CONSTRAINT ck_fund_rules_source_page CHECK (source_page IS NULL OR source_page > 0)
);

CREATE INDEX ix_fund_rules_instrument_code_dates
    ON fund_rules (instrument_id, rule_code, effective_from DESC, effective_to);

CREATE INDEX ix_fund_rules_essential
    ON fund_rules (instrument_id, is_essential, effective_from DESC);

-- A single legal entity may act in more than one role; roles are not embedded in its name.
CREATE TABLE fund_service_providers (
    id UUID PRIMARY KEY,
    cnpj VARCHAR(14),
    legal_name VARCHAR(250) NOT NULL,
    normalized_legal_name VARCHAR(250) NOT NULL,
    cvm_code VARCHAR(50),
    country_code VARCHAR(2) NOT NULL DEFAULT 'BR',
    status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
    source_type VARCHAR(30) NOT NULL DEFAULT 'MANUAL',
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT ck_fund_service_providers_cnpj CHECK (cnpj IS NULL OR cnpj ~ '^[0-9]{14}$'),
    CONSTRAINT ck_fund_service_providers_country CHECK (country_code ~ '^[A-Z]{2}$'),
    CONSTRAINT ck_fund_service_providers_status CHECK (status IN ('ACTIVE', 'INACTIVE')),
    CONSTRAINT ck_fund_service_providers_source CHECK (source_type IN ('CVM', 'MANUAL', 'OTHER'))
);

CREATE UNIQUE INDEX uq_fund_service_providers_cnpj
    ON fund_service_providers (cnpj) WHERE cnpj IS NOT NULL;
CREATE UNIQUE INDEX uq_fund_service_providers_normalized_name
    ON fund_service_providers (normalized_legal_name);
CREATE INDEX ix_fund_service_providers_name
    ON fund_service_providers USING gin (to_tsvector('simple', legal_name));

CREATE TABLE fund_service_provider_roles (
    provider_id UUID NOT NULL REFERENCES fund_service_providers(id) ON DELETE CASCADE,
    role VARCHAR(30) NOT NULL,
    PRIMARY KEY (provider_id, role),
    CONSTRAINT ck_fund_service_provider_role CHECK (role IN ('ADMINISTRATOR', 'MANAGER', 'CUSTODIAN'))
);

CREATE TABLE investment_instrument_fund_providers (
    id UUID PRIMARY KEY,
    instrument_id UUID NOT NULL REFERENCES investment_instruments(id) ON DELETE CASCADE,
    provider_id UUID NOT NULL REFERENCES fund_service_providers(id),
    role VARCHAR(30) NOT NULL,
    effective_from DATE,
    effective_to DATE,
    source_type VARCHAR(30) NOT NULL DEFAULT 'MANUAL',
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT ck_instrument_fund_provider_role CHECK (role IN ('ADMINISTRATOR', 'MANAGER', 'CUSTODIAN')),
    CONSTRAINT ck_instrument_fund_provider_dates CHECK (effective_to IS NULL OR effective_from IS NULL OR effective_to >= effective_from),
    CONSTRAINT ck_instrument_fund_provider_source CHECK (source_type IN ('CVM', 'MANUAL', 'OTHER'))
);

CREATE INDEX ix_instrument_fund_providers_instrument
    ON investment_instrument_fund_providers (instrument_id, role, effective_from DESC);
CREATE INDEX ix_instrument_fund_providers_provider
    ON investment_instrument_fund_providers (provider_id, role);
