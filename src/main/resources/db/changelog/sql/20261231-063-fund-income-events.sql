-- Owner-scoped fund income events, with explicit per-unit PU and lot-level tax/cost allocations.
CREATE TABLE public.fund_income_events (
    id uuid PRIMARY KEY,
    owner_id uuid NOT NULL REFERENCES public.app_users(id) ON DELETE RESTRICT,
    instrument_id uuid NOT NULL REFERENCES public.investment_instruments(id) ON DELETE RESTRICT,
    event_type varchar(24) NOT NULL CHECK (event_type IN ('INTEREST', 'AMORTIZATION', 'DISTRIBUTION')),
    nickname varchar(200) NOT NULL,
    announced_date date,
    record_date date NOT NULL,
    ex_date date,
    payment_date date NOT NULL,
    total_pu numeric(24, 8) NOT NULL CHECK (total_pu > 0),
    interest_pu numeric(24, 8) NOT NULL DEFAULT 0 CHECK (interest_pu >= 0),
    amortization_pu numeric(24, 8) NOT NULL DEFAULT 0 CHECK (amortization_pu >= 0),
    interest_percent numeric(9, 6),
    amortization_percent numeric(9, 6),
    idempotency_key varchar(128) NOT NULL,
    request_fingerprint varchar(64) NOT NULL,
    created_at timestamptz(6) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT ck_fund_income_event_pu_reconciliation
        CHECK (total_pu = interest_pu + amortization_pu),
    CONSTRAINT ck_fund_income_event_percentages
        CHECK (
            (interest_percent IS NULL OR interest_percent BETWEEN 0 AND 100)
            AND (amortization_percent IS NULL OR amortization_percent BETWEEN 0 AND 100)
            AND (interest_percent IS NULL OR amortization_percent IS NULL
                 OR interest_percent + amortization_percent = 100)
        ),
    CONSTRAINT ck_fund_income_event_dates
        CHECK (ex_date IS NULL OR ex_date <= record_date),
    CONSTRAINT uq_fund_income_event_idempotency UNIQUE (owner_id, idempotency_key)
);
CREATE INDEX ix_fund_income_events_owner_payment
    ON public.fund_income_events(owner_id, payment_date DESC, created_at DESC);
CREATE INDEX ix_fund_income_events_instrument_record
    ON public.fund_income_events(instrument_id, record_date DESC);

CREATE TABLE public.fund_income_event_portfolios (
    id uuid PRIMARY KEY,
    event_id uuid NOT NULL REFERENCES public.fund_income_events(id) ON DELETE RESTRICT,
    owner_id uuid NOT NULL REFERENCES public.app_users(id) ON DELETE RESTRICT,
    portfolio_id uuid NOT NULL REFERENCES public.portfolios(id) ON DELETE RESTRICT,
    eligible_quantity numeric(24, 8) NOT NULL CHECK (eligible_quantity > 0),
    gross_amount numeric(24, 8) NOT NULL CHECK (gross_amount >= 0),
    interest_amount numeric(24, 8) NOT NULL CHECK (interest_amount >= 0),
    amortization_amount numeric(24, 8) NOT NULL CHECK (amortization_amount >= 0),
    come_cotas_credit numeric(24, 8) NOT NULL DEFAULT 0 CHECK (come_cotas_credit >= 0),
    calculated_income_tax numeric(24, 8) NOT NULL DEFAULT 0 CHECK (calculated_income_tax >= 0),
    calculated_iof numeric(24, 8) NOT NULL DEFAULT 0 CHECK (calculated_iof >= 0),
    actual_income_tax numeric(24, 8) CHECK (actual_income_tax IS NULL OR actual_income_tax >= 0),
    actual_iof numeric(24, 8) CHECK (actual_iof IS NULL OR actual_iof >= 0),
    tax_source varchar(24) NOT NULL DEFAULT 'CALCULATED'
        CHECK (tax_source IN ('CALCULATED', 'MANUAL_ACTUAL')),
    tax_reason varchar(1000),
    tax_evidence_reference varchar(1500),
    interest_cash_entry_id uuid REFERENCES public.portfolio_cash_ledger_entries(id) ON DELETE RESTRICT,
    amortization_cash_entry_id uuid REFERENCES public.portfolio_cash_ledger_entries(id) ON DELETE RESTRICT,
    tax_cash_entry_id uuid REFERENCES public.portfolio_cash_ledger_entries(id) ON DELETE RESTRICT,
    created_at timestamptz(6) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uq_fund_income_event_portfolio UNIQUE (event_id, portfolio_id),
    CONSTRAINT ck_fund_income_event_portfolio_components
        CHECK (gross_amount = interest_amount + amortization_amount)
);
CREATE INDEX ix_fund_income_event_portfolios_portfolio
    ON public.fund_income_event_portfolios(portfolio_id, created_at DESC);

CREATE TABLE public.fund_income_event_lot_allocations (
    id uuid PRIMARY KEY,
    event_portfolio_id uuid NOT NULL REFERENCES public.fund_income_event_portfolios(id) ON DELETE RESTRICT,
    investment_lot_id uuid NOT NULL REFERENCES public.investment_lots(id) ON DELETE RESTRICT,
    eligible_quantity numeric(24, 8) NOT NULL CHECK (eligible_quantity > 0),
    interest_amount numeric(24, 8) NOT NULL CHECK (interest_amount >= 0),
    amortization_amount numeric(24, 8) NOT NULL CHECK (amortization_amount >= 0),
    come_cotas_credit numeric(24, 8) NOT NULL DEFAULT 0 CHECK (come_cotas_credit >= 0),
    cost_basis_before numeric(24, 8) NOT NULL CHECK (cost_basis_before >= 0),
    cost_basis_after numeric(24, 8) NOT NULL CHECK (cost_basis_after >= 0),
    holding_days integer NOT NULL CHECK (holding_days >= 0),
    tax_rule_id uuid REFERENCES public.fund_tax_rules(id) ON DELETE RESTRICT,
    income_tax_rate numeric(9, 6) CHECK (income_tax_rate IS NULL OR income_tax_rate BETWEEN 0 AND 1),
    calculated_income_tax numeric(24, 8) NOT NULL DEFAULT 0 CHECK (calculated_income_tax >= 0),
    calculated_iof numeric(24, 8) NOT NULL DEFAULT 0 CHECK (calculated_iof >= 0),
    actual_income_tax numeric(24, 8) CHECK (actual_income_tax IS NULL OR actual_income_tax >= 0),
    actual_iof numeric(24, 8) CHECK (actual_iof IS NULL OR actual_iof >= 0),
    created_at timestamptz(6) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uq_fund_income_event_lot UNIQUE (event_portfolio_id, investment_lot_id)
);
CREATE INDEX ix_fund_income_event_lot_allocations_lot
    ON public.fund_income_event_lot_allocations(investment_lot_id, created_at DESC);

CREATE TABLE public.fund_income_event_audit_history (
    id uuid PRIMARY KEY,
    owner_id uuid NOT NULL REFERENCES public.app_users(id) ON DELETE RESTRICT,
    event_id uuid NOT NULL REFERENCES public.fund_income_events(id) ON DELETE RESTRICT,
    action varchar(32) NOT NULL,
    actor_id uuid NOT NULL REFERENCES public.app_users(id) ON DELETE RESTRICT,
    reason varchar(1000),
    before_state jsonb,
    after_state jsonb,
    created_at timestamptz(6) NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE INDEX ix_fund_income_event_audit_owner_created
    ON public.fund_income_event_audit_history(owner_id, created_at DESC);

CREATE OR REPLACE FUNCTION public.prevent_fund_income_event_audit_mutation()
RETURNS trigger
LANGUAGE plpgsql
AS $$
BEGIN
    RAISE EXCEPTION 'fund_income_event_audit_history is append-only';
END;
$$;

CREATE TRIGGER trg_fund_income_event_audit_no_update_delete
BEFORE UPDATE OR DELETE ON public.fund_income_event_audit_history
FOR EACH ROW EXECUTE FUNCTION public.prevent_fund_income_event_audit_mutation();

CREATE TRIGGER trg_fund_income_event_audit_no_truncate
BEFORE TRUNCATE ON public.fund_income_event_audit_history
FOR EACH STATEMENT EXECUTE FUNCTION public.prevent_fund_income_event_audit_mutation();
