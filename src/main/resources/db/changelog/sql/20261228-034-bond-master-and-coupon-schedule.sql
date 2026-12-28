ALTER TABLE public.investment_instruments
    DROP CONSTRAINT IF EXISTS uk_instruments_normalized_code;

CREATE UNIQUE INDEX IF NOT EXISTS uk_instruments_non_fixed_income_code
    ON public.investment_instruments (normalized_code)
    WHERE asset_class <> 'FIXED_INCOME';

CREATE UNIQUE INDEX IF NOT EXISTS uk_instruments_fixed_income_code_maturity
    ON public.investment_instruments (normalized_code, maturity_date)
    WHERE asset_class = 'FIXED_INCOME' AND maturity_date IS NOT NULL;

CREATE UNIQUE INDEX IF NOT EXISTS uk_instruments_fixed_income_code_without_maturity
    ON public.investment_instruments (normalized_code)
    WHERE asset_class = 'FIXED_INCOME' AND maturity_date IS NULL;

DELETE FROM public.instrument_identifiers ii
USING public.investment_instruments i
WHERE ii.instrument_id = i.id AND ii.kind = 'CODE' AND i.asset_class = 'FIXED_INCOME';

CREATE TABLE public.bonds (
    code varchar(40) NOT NULL,
    maturity_date date NOT NULL,
    instrument_id uuid NOT NULL UNIQUE REFERENCES public.investment_instruments(id) ON DELETE RESTRICT,
    indexer varchar(30),
    contracted_rate numeric(18, 10),
    contracted_rate_unit varchar(40),
    issue_date date,
    accrual_start_date date,
    coupon_payments_per_year integer,
    pre_fixed_rate_percent numeric(18, 10),
    yield_day_basis varchar(20),
    yield_rate_convention varchar(20),
    day_count_convention varchar(30),
    amortization_type varchar(30),
    created_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT bonds_pkey PRIMARY KEY (code, maturity_date),
    CONSTRAINT ck_bonds_coupon_frequency CHECK (
        coupon_payments_per_year IS NULL OR coupon_payments_per_year IN (0, 1, 2, 4, 6, 12)),
    CONSTRAINT ck_bonds_issue_accrual_dates CHECK (
        issue_date IS NULL OR accrual_start_date IS NULL OR accrual_start_date >= issue_date),
    CONSTRAINT ck_bonds_accrual_maturity_dates CHECK (
        accrual_start_date IS NULL OR accrual_start_date <= maturity_date),
    CONSTRAINT ck_bonds_pre_fixed_rate CHECK (pre_fixed_rate_percent IS NULL OR pre_fixed_rate_percent >= 0),
    CONSTRAINT ck_bonds_yield_day_basis CHECK (
        yield_day_basis IS NULL OR yield_day_basis IN ('BUSINESS_DAYS', 'CALENDAR_DAYS')),
    CONSTRAINT ck_bonds_yield_rate_convention CHECK (
        yield_rate_convention IS NULL OR yield_rate_convention IN ('EXPONENTIAL', 'LINEAR'))
);

INSERT INTO public.bonds (code, maturity_date, instrument_id)
SELECT code, maturity_date, id
FROM public.investment_instruments
WHERE asset_class = 'FIXED_INCOME' AND maturity_date IS NOT NULL
ON CONFLICT (code, maturity_date) DO NOTHING;

CREATE TABLE public.bond_coupon_schedule (
    id uuid NOT NULL PRIMARY KEY,
    code varchar(40) NOT NULL,
    maturity_date date NOT NULL,
    coupon_number integer NOT NULL,
    payment_date date NOT NULL,
    amortization_percent numeric(9, 6) NOT NULL DEFAULT 0,
    amortization_basis varchar(30) NOT NULL DEFAULT 'ISSUE_VALUE',
    interest_reincorporated boolean NOT NULL DEFAULT false,
    created_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_bond_coupon_schedule_bond FOREIGN KEY (code, maturity_date)
        REFERENCES public.bonds(code, maturity_date) ON DELETE RESTRICT,
    CONSTRAINT uk_bond_coupon_number UNIQUE (code, maturity_date, coupon_number),
    CONSTRAINT uk_bond_coupon_date UNIQUE (code, maturity_date, payment_date),
    CONSTRAINT ck_bond_coupon_number CHECK (coupon_number > 0),
    CONSTRAINT ck_bond_coupon_amortization CHECK (amortization_percent BETWEEN 0 AND 100),
    CONSTRAINT ck_bond_coupon_amortization_basis CHECK (
        amortization_basis IN ('ISSUE_VALUE', 'COUPON_DATE_VALUE'))
);

CREATE INDEX idx_bond_coupon_schedule_payment_date ON public.bond_coupon_schedule (payment_date);

CREATE TABLE public.bond_coupon_schedule_audit_logs (
    id uuid NOT NULL PRIMARY KEY,
    code varchar(40) NOT NULL,
    maturity_date date NOT NULL,
    coupon_id uuid NOT NULL REFERENCES public.bond_coupon_schedule(id) ON DELETE RESTRICT,
    action varchar(20) NOT NULL CHECK (action IN ('CREATED', 'UPDATED')),
    changed_by_user_id uuid NOT NULL REFERENCES public.app_users(id) ON DELETE RESTRICT,
    previous_values jsonb NOT NULL,
    new_values jsonb NOT NULL,
    changed_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_bond_coupon_audit_bond FOREIGN KEY (code, maturity_date)
        REFERENCES public.bonds(code, maturity_date) ON DELETE RESTRICT
);

CREATE INDEX idx_bond_coupon_audit_bond_coupon
    ON public.bond_coupon_schedule_audit_logs (code, maturity_date, coupon_id, changed_at);

CREATE OR REPLACE FUNCTION public.prevent_bond_coupon_audit_mutation()
RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION 'Bond coupon schedule audit history is append-only';
END;
$$;

CREATE TRIGGER trg_bond_coupon_audit_immutable
BEFORE UPDATE OR DELETE ON public.bond_coupon_schedule_audit_logs
FOR EACH ROW EXECUTE FUNCTION public.prevent_bond_coupon_audit_mutation();
