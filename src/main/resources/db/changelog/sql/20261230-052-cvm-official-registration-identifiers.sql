-- CVM registration IDs are the canonical identity. CNPJ is a searchable fiscal identifier
-- and may be shared by related or historical fund/class registrations.
ALTER TABLE public.investment_instruments
    ADD COLUMN IF NOT EXISTS cvm_fund_registration_id varchar(100),
    ADD COLUMN IF NOT EXISTS cvm_class_registration_id varchar(100),
    ADD COLUMN IF NOT EXISTS cvm_subclass_id varchar(100);

DROP INDEX IF EXISTS public.uq_investment_instruments_cvm_cnpj;
CREATE INDEX IF NOT EXISTS ix_investment_instruments_cvm_cnpj
    ON public.investment_instruments (cvm_cnpj) WHERE cvm_cnpj IS NOT NULL;

CREATE UNIQUE INDEX IF NOT EXISTS uq_investment_instruments_cvm_fund_registration
    ON public.investment_instruments (cvm_fund_registration_id)
    WHERE cvm_fund_registration_id IS NOT NULL;
CREATE UNIQUE INDEX IF NOT EXISTS uq_investment_instruments_cvm_class_registration
    ON public.investment_instruments (cvm_class_registration_id)
    WHERE cvm_class_registration_id IS NOT NULL;
CREATE UNIQUE INDEX IF NOT EXISTS uq_investment_instruments_cvm_subclass
    ON public.investment_instruments (cvm_subclass_id)
    WHERE cvm_subclass_id IS NOT NULL;

-- The original inline CHECK has PostgreSQL's generated name.
ALTER TABLE public.instrument_identifiers
    DROP CONSTRAINT IF EXISTS ck_instrument_identifiers_kind;
ALTER TABLE public.instrument_identifiers
    DROP CONSTRAINT IF EXISTS instrument_identifiers_kind_check;
ALTER TABLE public.instrument_identifiers
    ALTER COLUMN kind TYPE varchar(30),
    ALTER COLUMN normalized_value TYPE varchar(200);
ALTER TABLE public.instrument_identifiers
    ADD CONSTRAINT ck_instrument_identifiers_kind
    CHECK (kind IN (
        'CODE', 'ISIN', 'SELIC_CODE', 'MARKET_DATA',
        'CVM_FUND_REGISTRATION', 'CVM_CLASS_REGISTRATION', 'CVM_SUBCLASS'
    ));
