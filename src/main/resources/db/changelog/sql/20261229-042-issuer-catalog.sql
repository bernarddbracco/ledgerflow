CREATE TABLE public.issuers (
    id UUID PRIMARY KEY,
    code VARCHAR(40) NOT NULL,
    name VARCHAR(150) NOT NULL,
    normalized_name VARCHAR(150) NOT NULL,
    is_federal BOOLEAN NOT NULL DEFAULT FALSE,
    country_code VARCHAR(2),
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT uk_issuers_code UNIQUE (code),
    CONSTRAINT uk_issuers_normalized_name UNIQUE (normalized_name),
    CONSTRAINT ck_issuers_country_code CHECK (country_code IS NULL OR country_code ~ '^[A-Z]{2}$')
);

INSERT INTO public.issuers
    (id, code, name, normalized_name, is_federal, country_code, created_at, updated_at)
VALUES
    ('019b0000-0000-7000-8000-000000000001',
     'TESOURO_DIRETO', 'Tesouro Direto', 'tesouro direto', TRUE, 'BR', NOW(), NOW());