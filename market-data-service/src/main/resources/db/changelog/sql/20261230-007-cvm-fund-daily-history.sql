-- Lossless daily observations from the CVM Informe Diário, including all available history.
CREATE TABLE cvm_fund_daily_observations (
    id BIGSERIAL PRIMARY KEY,
    entity_type VARCHAR(20) NOT NULL,
    cnpj_fundo VARCHAR(14),
    cnpj_classe VARCHAR(14),
    id_subclasse VARCHAR(100),
    reference_date DATE NOT NULL,
    nav NUMERIC(24, 12),
    net_assets NUMERIC(24, 2),
    daily_subscriptions NUMERIC(24, 2),
    daily_redemptions NUMERIC(24, 2),
    shareholder_count BIGINT,
    source_resource_url VARCHAR(1500) NOT NULL,
    source_updated_at TIMESTAMPTZ,
    imported_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT ck_cvm_daily_entity_type CHECK (entity_type IN ('FUND', 'CLASS', 'SUBCLASS')),
    CONSTRAINT ck_cvm_daily_fund_cnpj CHECK (cnpj_fundo IS NULL OR cnpj_fundo ~ '^[0-9]{14}$'),
    CONSTRAINT ck_cvm_daily_class_cnpj CHECK (cnpj_classe IS NULL OR cnpj_classe ~ '^[0-9]{14}$'),
    CONSTRAINT ck_cvm_daily_observation_entity CHECK (
        (entity_type = 'FUND' AND cnpj_fundo IS NOT NULL AND cnpj_classe IS NULL AND id_subclasse IS NULL)
        OR (entity_type = 'CLASS' AND cnpj_classe IS NOT NULL AND id_subclasse IS NULL)
        OR (entity_type = 'SUBCLASS' AND cnpj_classe IS NOT NULL AND id_subclasse IS NOT NULL)
    )
);

CREATE UNIQUE INDEX uq_cvm_fund_daily_observation
    ON cvm_fund_daily_observations (
        entity_type, COALESCE(cnpj_fundo, ''), COALESCE(cnpj_classe, ''),
        COALESCE(id_subclasse, ''), reference_date
    );

CREATE INDEX ix_cvm_fund_daily_observations_date
    ON cvm_fund_daily_observations (reference_date DESC);
CREATE INDEX ix_cvm_fund_daily_observations_fund
    ON cvm_fund_daily_observations (cnpj_fundo, reference_date DESC)
    WHERE cnpj_fundo IS NOT NULL;
CREATE INDEX ix_cvm_fund_daily_observations_class
    ON cvm_fund_daily_observations (cnpj_classe, reference_date DESC)
    WHERE cnpj_classe IS NOT NULL;
