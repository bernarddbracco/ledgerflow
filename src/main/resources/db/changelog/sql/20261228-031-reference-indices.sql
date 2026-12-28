CREATE TABLE public.reference_indices (
    id UUID PRIMARY KEY,
    code VARCHAR(30) NOT NULL,
    name VARCHAR(120) NOT NULL,
    periodicity VARCHAR(10) NOT NULL,
    rate_basis VARCHAR(20) NOT NULL DEFAULT 'PERIOD_RATE',
    reference_previous_month BOOLEAN NOT NULL DEFAULT FALSE,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    source VARCHAR(80) NOT NULL DEFAULT 'MANUAL',
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uk_reference_indices_code UNIQUE (code),
    CONSTRAINT ck_reference_indices_periodicity CHECK (periodicity IN ('DAILY', 'MONTHLY')),
    CONSTRAINT ck_reference_indices_rate_basis CHECK (rate_basis IN ('PERIOD_RATE', 'ANNUALIZED_RATE')),
    CONSTRAINT ck_reference_indices_annualized_daily CHECK (rate_basis <> 'ANNUALIZED_RATE' OR periodicity = 'DAILY'),
    CONSTRAINT ck_reference_indices_previous_month CHECK (
        reference_previous_month = FALSE OR periodicity = 'MONTHLY'
    )
);

CREATE TABLE public.reference_index_observations (
    id UUID PRIMARY KEY,
    index_id UUID NOT NULL REFERENCES public.reference_indices(id),
    reference_date DATE NOT NULL,
    publication_date DATE NOT NULL,
    value NUMERIC(24, 16) NOT NULL,
    daily_variation NUMERIC(24, 16) NOT NULL,
    period_business_days SMALLINT,
    source VARCHAR(80) NOT NULL DEFAULT 'MANUAL',
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uk_reference_index_observations_date UNIQUE (index_id, reference_date),
    CONSTRAINT ck_reference_index_observations_value CHECK (value > -1),
    CONSTRAINT ck_reference_index_observations_daily_variation CHECK (daily_variation > -1),
    CONSTRAINT ck_reference_index_observations_period_days CHECK (
        period_business_days IS NULL OR period_business_days BETWEEN 1 AND 366
    )
);

CREATE INDEX idx_reference_index_observations_lookup
    ON public.reference_index_observations (index_id, reference_date DESC);

INSERT INTO public.reference_indices
    (id, code, name, periodicity, rate_basis, reference_previous_month, active, source)
VALUES
    ('03100000-0000-7000-8000-000000000001', 'CDI', 'Certificado de Depósito Interbancário', 'DAILY', 'ANNUALIZED_RATE', FALSE, TRUE, 'B3'),
    ('03100000-0000-7000-8000-000000000002', 'IPCA', 'Índice Nacional de Preços ao Consumidor Amplo', 'MONTHLY', 'PERIOD_RATE', TRUE, TRUE, 'IBGE'),
    ('03100000-0000-7000-8000-000000000003', 'CPI', 'Consumer Price Index', 'MONTHLY', 'PERIOD_RATE', TRUE, TRUE, 'BLS');
