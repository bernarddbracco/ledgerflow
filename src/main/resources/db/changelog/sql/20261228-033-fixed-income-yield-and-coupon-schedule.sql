ALTER TABLE public.investment_lots
    ADD COLUMN pre_fixed_rate_percent NUMERIC(18, 10),
    ADD COLUMN yield_day_basis VARCHAR(20),
    ADD COLUMN yield_rate_convention VARCHAR(20),
    ADD CONSTRAINT ck_investment_lots_pre_fixed_rate CHECK (
        pre_fixed_rate_percent IS NULL OR pre_fixed_rate_percent >= 0
    ),
    ADD CONSTRAINT ck_investment_lots_yield_day_basis CHECK (
        yield_day_basis IS NULL OR yield_day_basis IN ('BUSINESS_DAYS', 'CALENDAR_DAYS')
    ),
    ADD CONSTRAINT ck_investment_lots_yield_rate_convention CHECK (
        yield_rate_convention IS NULL OR yield_rate_convention IN ('EXPONENTIAL', 'LINEAR')
    );

CREATE TABLE public.investment_lot_coupon_schedule (
    id UUID PRIMARY KEY,
    investment_lot_id UUID NOT NULL REFERENCES public.investment_lots(id),
    coupon_number INTEGER NOT NULL,
    payment_date DATE NOT NULL,
    amortization_percent NUMERIC(9, 6) NOT NULL DEFAULT 0,
    amortization_basis VARCHAR(30) NOT NULL DEFAULT 'ISSUE_VALUE',
    interest_reincorporated BOOLEAN NOT NULL DEFAULT FALSE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uk_investment_lot_coupon_number UNIQUE (investment_lot_id, coupon_number),
    CONSTRAINT uk_investment_lot_coupon_date UNIQUE (investment_lot_id, payment_date),
    CONSTRAINT ck_investment_lot_coupon_number CHECK (coupon_number > 0),
    CONSTRAINT ck_investment_lot_coupon_amortization CHECK (amortization_percent BETWEEN 0 AND 100),
    CONSTRAINT ck_investment_lot_coupon_amortization_basis CHECK (
        amortization_basis IN ('ISSUE_VALUE', 'COUPON_DATE_VALUE')
    )
);

CREATE INDEX idx_investment_lot_coupon_schedule_date
    ON public.investment_lot_coupon_schedule (investment_lot_id, payment_date);
