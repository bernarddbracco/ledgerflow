ALTER TABLE public.investors
    ADD COLUMN nationality_country_code varchar(2) NOT NULL DEFAULT 'BR',
    ADD COLUMN tax_residence_country_code varchar(2) NOT NULL DEFAULT 'BR',
    ADD COLUMN tax_residency_status varchar(24) NOT NULL DEFAULT 'BRAZIL_RESIDENT',
    ADD COLUMN foreign_tax_id varchar(80),
    ADD COLUMN foreign_tax_id_country_code varchar(2),
    ADD COLUMN tax_jurisdiction_status varchar(20) NOT NULL DEFAULT 'NON_FAVORED',
    ADD COLUMN non_resident_regime varchar(24) NOT NULL DEFAULT 'NOT_APPLICABLE',
    ADD COLUMN brazilian_representative_name varchar(150),
    ADD COLUMN brazilian_custodian_name varchar(150),
    ADD COLUMN brazilian_settlement_bank_name varchar(150),
    ADD COLUMN brazilian_registration_reference varchar(100),
    ADD COLUMN tax_documentation_reference varchar(1000),
    ADD COLUMN legal_entity_type varchar(30),
    ADD COLUMN brazilian_tax_regime varchar(30) NOT NULL DEFAULT 'NOT_APPLICABLE',
    ADD COLUMN tax_treaty_benefit_claimed boolean NOT NULL DEFAULT false,
    ADD COLUMN tax_profile_effective_from date NOT NULL DEFAULT DATE '1900-01-01';

UPDATE public.investors
   SET legal_entity_type = 'COMPANY'
 WHERE type = 'INSTITUTIONAL' AND legal_entity_type IS NULL;

ALTER TABLE public.investors
    ADD CONSTRAINT ck_investors_tax_residence_country
        CHECK (tax_residence_country_code ~ '^[A-Z]{2}$'),
    ADD CONSTRAINT ck_investors_tax_residency_status
        CHECK (tax_residency_status IN ('BRAZIL_RESIDENT', 'BRAZIL_NON_RESIDENT')),
    ADD CONSTRAINT ck_investors_foreign_tax_id_country
        CHECK (foreign_tax_id_country_code IS NULL OR foreign_tax_id_country_code ~ '^[A-Z]{2}$'),
    ADD CONSTRAINT ck_investors_tax_jurisdiction_status
        CHECK (tax_jurisdiction_status IN ('NON_FAVORED', 'FAVORED', 'UNVERIFIED')),
    ADD CONSTRAINT ck_investors_non_resident_regime
        CHECK (non_resident_regime IN ('NOT_APPLICABLE', 'CMN_REGISTERED', 'STANDARD')),
    ADD CONSTRAINT ck_investors_legal_entity_type
        CHECK (legal_entity_type IS NULL OR legal_entity_type IN (
            'COMPANY', 'FUND', 'TRUST', 'PENSION_FUND', 'SOVEREIGN_WEALTH_FUND', 'OTHER')),
    ADD CONSTRAINT ck_investors_legal_entity_type_by_investor_type
        CHECK ((type = 'INDIVIDUAL' AND legal_entity_type IS NULL)
            OR (type = 'INSTITUTIONAL' AND legal_entity_type IS NOT NULL)),
    ADD CONSTRAINT ck_investors_brazilian_tax_regime
        CHECK (brazilian_tax_regime IN ('NOT_APPLICABLE', 'LUCRO_REAL', 'LUCRO_PRESUMIDO', 'SIMPLES_NACIONAL', 'OTHER')),
    ADD CONSTRAINT ck_investors_brazilian_tax_regime_by_type
        CHECK (type = 'INSTITUTIONAL' OR brazilian_tax_regime = 'NOT_APPLICABLE'),
    ADD CONSTRAINT ck_investors_cmn_non_resident_registration
        CHECK (non_resident_regime <> 'CMN_REGISTERED' OR (
            tax_residency_status = 'BRAZIL_NON_RESIDENT'
            AND document_number IS NOT NULL
            AND brazilian_representative_name IS NOT NULL
            AND brazilian_custodian_name IS NOT NULL
            AND brazilian_settlement_bank_name IS NOT NULL
            AND brazilian_registration_reference IS NOT NULL
        )),
    ADD CONSTRAINT ck_investors_tax_treaty_evidence
        CHECK (NOT tax_treaty_benefit_claimed OR tax_documentation_reference IS NOT NULL);

ALTER TABLE public.bonds
    ADD COLUMN issuer_country_code varchar(2) NOT NULL DEFAULT 'BR',
    ADD COLUMN bond_category varchar(24) NOT NULL DEFAULT 'OTHER',
    ADD COLUMN brazilian_tax_incentive varchar(30) NOT NULL DEFAULT 'NONE';

ALTER TABLE public.bonds
    ADD CONSTRAINT ck_bonds_issuer_country
        CHECK (issuer_country_code ~ '^[A-Z]{2}$'),
    ADD CONSTRAINT ck_bonds_category
        CHECK (bond_category IN ('GOVERNMENT', 'CORPORATE', 'SUPRANATIONAL', 'MUNICIPAL', 'OTHER')),
    ADD CONSTRAINT ck_bonds_brazilian_tax_incentive
        CHECK (brazilian_tax_incentive IN ('NONE', 'LAW_12431_DEBENTURE'));

ALTER TABLE public.bond_payment_events
    ADD COLUMN fx_rate_to_brl numeric(24, 12) NOT NULL DEFAULT 1,
    ADD COLUMN fx_rate_source varchar(100);
UPDATE public.bond_payment_events
   SET fx_rate_source = 'LEGACY_NOT_RECORDED'
 WHERE currency <> 'BRL' AND fx_rate_source IS NULL;

ALTER TABLE public.bond_payment_events
    ADD CONSTRAINT ck_bond_payment_event_fx_rate CHECK (fx_rate_to_brl > 0),
    ADD CONSTRAINT ck_bond_payment_event_fx_source CHECK (
        (currency = 'BRL' AND fx_rate_source IS NULL)
        OR (currency <> 'BRL' AND fx_rate_source IS NOT NULL AND length(trim(fx_rate_source)) > 0)
    );

ALTER TABLE public.bond_payment_events
    DROP CONSTRAINT IF EXISTS ck_bond_payment_event_tax_regime;
ALTER TABLE public.bond_payment_events
    ADD CONSTRAINT ck_bond_payment_event_tax_regime
        CHECK (tax_regime IN ('STANDARD_REGRESSIVE', 'INCOME_TAX_EXEMPT', 'EXEMPT', 'INVESTOR_PROFILE'));

ALTER TABLE public.bond_payment_event_portfolios
    ADD COLUMN tax_treatment_code varchar(60) NOT NULL DEFAULT 'LEGACY_STANDARD_REGRESSIVE',
    ADD COLUMN tax_collection_mode varchar(40) NOT NULL DEFAULT 'WITHHELD_AT_SOURCE',
    ADD COLUMN investor_tax_profile_snapshot jsonb NOT NULL DEFAULT '{}'::jsonb;

ALTER TABLE public.bond_payment_event_lot_allocations
    ADD COLUMN tax_treatment_code varchar(60) NOT NULL DEFAULT 'LEGACY_STANDARD_REGRESSIVE',
    ADD COLUMN tax_collection_mode varchar(40) NOT NULL DEFAULT 'WITHHELD_AT_SOURCE';

ALTER TABLE public.bond_payment_event_portfolios
    ADD CONSTRAINT ck_bond_payment_portfolio_tax_collection
        CHECK (tax_collection_mode IN ('WITHHELD_AT_SOURCE', 'ANNUAL_TAX_ESTIMATE', 'FOREIGN_WITHHOLDING_REVIEW', 'EXEMPT'));

ALTER TABLE public.bond_payment_event_lot_allocations
    ADD CONSTRAINT ck_bond_payment_lot_tax_collection
        CHECK (tax_collection_mode IN ('WITHHELD_AT_SOURCE', 'ANNUAL_TAX_ESTIMATE', 'FOREIGN_WITHHOLDING_REVIEW', 'EXEMPT'));

