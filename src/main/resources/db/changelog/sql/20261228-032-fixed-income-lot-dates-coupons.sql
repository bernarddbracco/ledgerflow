ALTER TABLE public.investment_lots
    ADD COLUMN issue_date DATE,
    ADD COLUMN accrual_start_date DATE,
    ADD COLUMN coupon_payments_per_year SMALLINT;

ALTER TABLE public.investment_lots
    ADD CONSTRAINT ck_investment_lots_coupon_frequency
        CHECK (coupon_payments_per_year IS NULL OR coupon_payments_per_year IN (0, 1, 2, 4, 6, 12)),
    ADD CONSTRAINT ck_investment_lots_issue_accrual_dates
        CHECK (issue_date IS NULL OR accrual_start_date IS NULL OR accrual_start_date >= issue_date),
    ADD CONSTRAINT ck_investment_lots_accrual_maturity_dates
        CHECK (accrual_start_date IS NULL OR maturity_date IS NULL OR maturity_date >= accrual_start_date);
