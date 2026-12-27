-- Daily portfolio position and cash history foundations.
-- Source records remain authoritative; snapshots are rebuildable projections.

CREATE TABLE public.investment_transaction_audit_logs (
    id uuid PRIMARY KEY,
    investment_transaction_id uuid NOT NULL
        REFERENCES public.investment_transactions(id) ON DELETE RESTRICT,
    revision integer NOT NULL,
    action varchar(16) NOT NULL
        CHECK (action IN ('CREATED', 'CORRECTED', 'REPROCESSED', 'VOIDED')),
    actor varchar(150) NOT NULL,
    reason varchar(500) NOT NULL,
    occurred_at timestamptz(6) NOT NULL,
    before_values jsonb NULL,
    after_values jsonb NOT NULL,
    CONSTRAINT uk_investment_transaction_audit_revision
        UNIQUE (investment_transaction_id, revision)
);

CREATE INDEX idx_investment_transaction_audit_history
    ON public.investment_transaction_audit_logs
       (investment_transaction_id, occurred_at DESC);


-- Seed an explicit baseline revision for every transaction that predates audit support.
-- The original operator/reason cannot be recovered and is labelled as a system migration.
INSERT INTO public.investment_transaction_audit_logs (
    id, investment_transaction_id, revision, action, actor, reason,
    occurred_at, before_values, after_values
)
SELECT
    gen_random_uuid(),
    t.id,
    1,
    'CREATED',
    'SYSTEM_MIGRATION',
    'Existing investment transaction imported during audit-history rollout',
    COALESCE(t.created_at, CURRENT_TIMESTAMP),
    NULL,
    jsonb_build_object(
        'id', t.id,
        'ownerId', t.owner_id,
        'portfolioId', t.portfolio_id,
        'instrumentId', t.instrument_id,
        'side', t.side,
        'quantity', t.quantity,
        'unitPrice', t.unit_price,
        'fees', t.fees,
        'grossAmount', t.gross_amount,
        'netAmount', t.net_amount,
        'currency', t.currency,
        'tradeDate', t.trade_date,
        'settlementDate', t.settlement_date,
        'status', t.status,
        'allocationMethod', t.allocation_method
    )
FROM public.investment_transactions t;

CREATE TABLE public.portfolio_cash_ledger_entries (
    id uuid PRIMARY KEY,
    owner_id uuid NOT NULL REFERENCES public.app_users(id) ON DELETE RESTRICT,
    portfolio_id uuid NOT NULL REFERENCES public.portfolios(id) ON DELETE RESTRICT,
    currency varchar(3) NOT NULL,
    entry_type varchar(24) NOT NULL
        CHECK (entry_type IN (
            'INVESTMENT_BUY', 'INVESTMENT_SELL', 'CONTRIBUTION', 'WITHDRAWAL',
            'DIVIDEND', 'INTEREST', 'AMORTIZATION', 'FEE', 'TAX',
            'ADJUSTMENT', 'REVERSAL'
        )),
    effective_date date NOT NULL,
    signed_amount numeric(24, 8) NOT NULL,
    description varchar(500) NULL,
    source_transaction_id uuid NULL
        REFERENCES public.investment_transactions(id) ON DELETE RESTRICT,
    reverses_entry_id uuid NULL
        REFERENCES public.portfolio_cash_ledger_entries(id) ON DELETE RESTRICT,
    correction_group_id uuid NULL,
    created_at timestamptz(6) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT portfolio_cash_entry_sign_check CHECK (signed_amount <> 0),
    CONSTRAINT portfolio_cash_investment_source_check CHECK (
        (entry_type IN ('INVESTMENT_BUY', 'INVESTMENT_SELL') AND source_transaction_id IS NOT NULL)
        OR (entry_type NOT IN ('INVESTMENT_BUY', 'INVESTMENT_SELL') AND source_transaction_id IS NULL)
    )
);

-- One initial cash impact per transaction, plus one impact per correction revision.
CREATE UNIQUE INDEX uk_portfolio_cash_investment_source
    ON public.portfolio_cash_ledger_entries(source_transaction_id)
    WHERE source_transaction_id IS NOT NULL AND correction_group_id IS NULL;

CREATE UNIQUE INDEX uk_portfolio_cash_investment_correction
    ON public.portfolio_cash_ledger_entries(source_transaction_id, correction_group_id)
    WHERE source_transaction_id IS NOT NULL AND correction_group_id IS NOT NULL;

CREATE INDEX idx_portfolio_cash_ledger_daily
    ON public.portfolio_cash_ledger_entries(portfolio_id, currency, effective_date, created_at);

CREATE INDEX idx_portfolio_cash_ledger_correction
    ON public.portfolio_cash_ledger_entries(correction_group_id)
    WHERE correction_group_id IS NOT NULL;

-- Backfill cash effects of existing confirmed investment transactions.
-- BUY consumes cash; SELL generates cash. Settlement date is used for cash accounting.
INSERT INTO public.portfolio_cash_ledger_entries (
    id, owner_id, portfolio_id, currency, entry_type, effective_date,
    signed_amount, description, source_transaction_id, created_at
)
SELECT
    gen_random_uuid(),
    t.owner_id,
    t.portfolio_id,
    t.currency,
    CASE WHEN t.side = 'BUY' THEN 'INVESTMENT_BUY' ELSE 'INVESTMENT_SELL' END,
    t.settlement_date,
    CASE WHEN t.side = 'BUY' THEN -t.net_amount ELSE t.net_amount END,
    'Cash impact backfilled from investment transaction',
    t.id,
    COALESCE(t.created_at, CURRENT_TIMESTAMP)
FROM public.investment_transactions t
WHERE t.status = 'CONFIRMED'
  AND NOT EXISTS (
      SELECT 1
      FROM public.portfolio_cash_ledger_entries e
      WHERE e.source_transaction_id = t.id
  );

CREATE TABLE public.portfolio_position_snapshots (
    id uuid PRIMARY KEY,
    portfolio_id uuid NOT NULL REFERENCES public.portfolios(id) ON DELETE RESTRICT,
    instrument_id uuid NOT NULL REFERENCES public.investment_instruments(id) ON DELETE RESTRICT,
    reference_date date NOT NULL,
    quantity numeric(24, 8) NOT NULL,
    average_cost numeric(24, 8) NOT NULL,
    cost_basis numeric(24, 8) NOT NULL,
    closing_price numeric(24, 8) NULL,
    market_value numeric(24, 8) NULL,
    realized_pnl numeric(24, 8) NOT NULL DEFAULT 0,
    unrealized_pnl numeric(24, 8) NULL,
    currency varchar(3) NOT NULL,
    calculation_version integer NOT NULL DEFAULT 1,
    calculated_at timestamptz(6) NOT NULL,
    CONSTRAINT uk_portfolio_position_snapshot_day
        UNIQUE (portfolio_id, instrument_id, reference_date),
    CONSTRAINT portfolio_position_snapshot_quantity_check CHECK (quantity >= 0)
);

CREATE INDEX idx_portfolio_position_snapshots_history
    ON public.portfolio_position_snapshots(portfolio_id, reference_date DESC);

CREATE TABLE public.portfolio_cash_snapshots (
    id uuid PRIMARY KEY,
    portfolio_id uuid NOT NULL REFERENCES public.portfolios(id) ON DELETE RESTRICT,
    reference_date date NOT NULL,
    currency varchar(3) NOT NULL,
    opening_balance numeric(24, 8) NOT NULL,
    inflows numeric(24, 8) NOT NULL,
    outflows numeric(24, 8) NOT NULL,
    closing_balance numeric(24, 8) NOT NULL,
    calculation_version integer NOT NULL DEFAULT 1,
    calculated_at timestamptz(6) NOT NULL,
    CONSTRAINT uk_portfolio_cash_snapshot_day
        UNIQUE (portfolio_id, currency, reference_date)
);

CREATE INDEX idx_portfolio_cash_snapshots_history
    ON public.portfolio_cash_snapshots(portfolio_id, currency, reference_date DESC);
