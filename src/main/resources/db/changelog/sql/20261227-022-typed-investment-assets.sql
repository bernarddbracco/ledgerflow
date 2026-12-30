ALTER TABLE public.investment_instruments
    ADD COLUMN futures_point_value NUMERIC(24, 8),
    ADD COLUMN fund_type VARCHAR(30);

UPDATE public.investment_instruments
SET fund_type = 'OTHER'
WHERE asset_class IN ('INVESTMENT_FUND', 'ETF', 'REAL_ESTATE_FUND');

ALTER TABLE public.investment_instruments
    ADD CONSTRAINT ck_instruments_futures_point_value
        CHECK (
            (asset_class = 'FUTURES' AND futures_point_value IS NOT NULL AND futures_point_value > 0)
            OR (asset_class <> 'FUTURES' AND futures_point_value IS NULL)
        ),
    ADD CONSTRAINT ck_instruments_fund_type
        CHECK (
            (asset_class IN ('INVESTMENT_FUND', 'ETF', 'REAL_ESTATE_FUND') AND fund_type IS NOT NULL)
            OR (asset_class NOT IN ('INVESTMENT_FUND', 'ETF', 'REAL_ESTATE_FUND') AND fund_type IS NULL)
        );
