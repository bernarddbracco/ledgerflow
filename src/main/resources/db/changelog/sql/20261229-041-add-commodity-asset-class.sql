ALTER TABLE public.investment_instruments
    DROP CONSTRAINT IF EXISTS investment_instruments_asset_class_check;

ALTER TABLE public.investment_instruments
    ADD CONSTRAINT investment_instruments_asset_class_check
    CHECK (asset_class IN (
        'FIXED_INCOME',
        'EQUITY',
        'FUTURES',
        'OPTIONS',
        'INVESTMENT_FUND',
        'ETF',
        'REAL_ESTATE_FUND',
        'CASH',
        'COMMODITY',
        'OTHER'
    ));
