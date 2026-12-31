CREATE TABLE public.portfolio_transfer_operations (
    id uuid PRIMARY KEY,
    owner_id uuid NOT NULL REFERENCES public.app_users(id) ON DELETE RESTRICT,
    source_portfolio_id uuid NOT NULL REFERENCES public.portfolios(id) ON DELETE RESTRICT,
    destination_portfolio_id uuid NOT NULL REFERENCES public.portfolios(id) ON DELETE RESTRICT,
    source_cash_entry_id uuid NOT NULL REFERENCES public.portfolio_cash_ledger_entries(id) ON DELETE RESTRICT,
    destination_cash_entry_id uuid NOT NULL REFERENCES public.portfolio_cash_ledger_entries(id) ON DELETE RESTRICT,
    effective_date date NOT NULL,
    currency varchar(3) NOT NULL,
    amount numeric(24, 2) NOT NULL CHECK (amount > 0),
    idempotency_key varchar(128) NOT NULL,
    request_fingerprint varchar(64) NOT NULL,
    created_at timestamptz(6) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT ck_portfolio_transfer_distinct_portfolios
        CHECK (source_portfolio_id <> destination_portfolio_id),
    CONSTRAINT uk_portfolio_transfer_owner_idempotency
        UNIQUE (owner_id, idempotency_key)
);

CREATE INDEX idx_portfolio_transfer_source_date
    ON public.portfolio_transfer_operations(source_portfolio_id, effective_date DESC);

CREATE INDEX idx_portfolio_transfer_destination_date
    ON public.portfolio_transfer_operations(destination_portfolio_id, effective_date DESC);
