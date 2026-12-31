-- Fund legal domicile is independent from fund type, currency and investor residence.
ALTER TABLE public.investment_instruments
    ADD COLUMN IF NOT EXISTS fund_domicile varchar(20);

UPDATE public.investment_instruments
   SET fund_domicile = 'ONSHORE'
 WHERE asset_class IN ('INVESTMENT_FUND', 'ETF', 'REAL_ESTATE_FUND')
   AND fund_domicile IS NULL;

ALTER TABLE public.investment_instruments
    DROP CONSTRAINT IF EXISTS ck_investment_instruments_fund_domicile;
ALTER TABLE public.investment_instruments
    ADD CONSTRAINT ck_investment_instruments_fund_domicile
    CHECK (
        (asset_class IN ('INVESTMENT_FUND', 'ETF', 'REAL_ESTATE_FUND')
            AND fund_domicile IN ('ONSHORE', 'OFFSHORE'))
        OR (asset_class NOT IN ('INVESTMENT_FUND', 'ETF', 'REAL_ESTATE_FUND')
            AND fund_domicile IS NULL)
    );

ALTER TABLE public.fund_income_event_portfolios
    ADD COLUMN IF NOT EXISTS fund_domicile varchar(20),
    ADD COLUMN IF NOT EXISTS fund_type varchar(30),
    ADD COLUMN IF NOT EXISTS fund_tax_profile_snapshot jsonb NOT NULL DEFAULT '{}'::jsonb;

-- Distinguish offshore manual tax review from ordinary user-entered actual taxes.
ALTER TABLE public.fund_income_event_portfolios
    DROP CONSTRAINT IF EXISTS fund_income_event_portfolios_tax_source_check;
ALTER TABLE public.fund_income_event_portfolios
    ADD CONSTRAINT fund_income_event_portfolios_tax_source_check
    CHECK (tax_source IN ('CALCULATED', 'MANUAL_ACTUAL', 'MANUAL_OFFSHORE_REVIEW', 'MANUAL_PROFILE_REVIEW'));

