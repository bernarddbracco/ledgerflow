CREATE TABLE public.bond_payment_events (
    id uuid PRIMARY KEY,
    owner_id uuid NOT NULL REFERENCES public.app_users(id) ON DELETE RESTRICT,
    instrument_id uuid NOT NULL REFERENCES public.investment_instruments(id) ON DELETE RESTRICT,
    bond_coupon_id uuid NULL REFERENCES public.bond_coupon_schedule(id) ON DELETE RESTRICT,
    event_type varchar(20) NOT NULL,
    nickname varchar(200) NOT NULL,
    payment_date date NOT NULL,
    currency varchar(3) NOT NULL,
    interest_pu numeric(24, 8),
    amortized_pu numeric(24, 8),
    maturity_pu numeric(24, 8),
    total_pu numeric(24, 8) NOT NULL,
    interest_reincorporated boolean NOT NULL DEFAULT false,
    tax_regime varchar(30) NOT NULL DEFAULT 'STANDARD_REGRESSIVE',
    idempotency_key varchar(120) NOT NULL,
    request_fingerprint char(64) NOT NULL,
    created_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT ck_bond_payment_event_type CHECK (event_type IN ('COUPON', 'AMORTIZATION', 'MATURITY')),
    CONSTRAINT ck_bond_payment_event_pu CHECK (
        total_pu > 0
        AND (interest_pu IS NULL OR interest_pu >= 0)
        AND (amortized_pu IS NULL OR amortized_pu >= 0)
        AND (maturity_pu IS NULL OR maturity_pu > 0)
        AND (
            (event_type = 'COUPON' AND interest_pu > 0 AND COALESCE(amortized_pu, 0) = 0 AND maturity_pu IS NULL)
            OR (event_type = 'AMORTIZATION' AND COALESCE(interest_pu, 0) >= 0 AND amortized_pu > 0 AND maturity_pu IS NULL)
            OR (event_type = 'MATURITY' AND maturity_pu > 0 AND interest_pu IS NULL AND amortized_pu IS NULL
                AND interest_reincorporated = false)
        )
    ),
    CONSTRAINT ck_bond_payment_event_tax_regime CHECK (
        tax_regime IN ('STANDARD_REGRESSIVE', 'INCOME_TAX_EXEMPT', 'EXEMPT')
    ),
    CONSTRAINT uk_bond_payment_event_owner_idempotency UNIQUE (owner_id, idempotency_key),
    CONSTRAINT uk_bond_payment_event_owner_fingerprint UNIQUE (owner_id, request_fingerprint),
    CONSTRAINT uk_bond_payment_event_owner_instrument_date UNIQUE (owner_id, instrument_id, payment_date)
);

CREATE INDEX ix_bond_payment_events_owner_date
    ON public.bond_payment_events (owner_id, payment_date DESC, created_at DESC);
CREATE INDEX ix_bond_payment_events_instrument_date
    ON public.bond_payment_events (instrument_id, payment_date DESC);

CREATE TABLE public.bond_payment_event_portfolios (
    id uuid PRIMARY KEY,
    owner_id uuid NOT NULL REFERENCES public.app_users(id) ON DELETE RESTRICT,
    event_id uuid NOT NULL REFERENCES public.bond_payment_events(id) ON DELETE RESTRICT,
    portfolio_id uuid NOT NULL REFERENCES public.portfolios(id) ON DELETE RESTRICT,
    eligible_quantity numeric(24, 8) NOT NULL,
    interest_amount numeric(24, 8) NOT NULL DEFAULT 0,
    principal_amortized_amount numeric(24, 8) NOT NULL DEFAULT 0,
    principal_redeemed_amount numeric(24, 8) NOT NULL DEFAULT 0,
    realized_loss numeric(24, 8) NOT NULL DEFAULT 0,
    gross_cash_amount numeric(24, 8) NOT NULL DEFAULT 0,
    calculated_ir numeric(24, 8) NOT NULL DEFAULT 0,
    calculated_iof numeric(24, 8) NOT NULL DEFAULT 0,
    actual_ir numeric(24, 8),
    actual_iof numeric(24, 8),
    net_cash_amount numeric(24, 8) NOT NULL DEFAULT 0,
    quantity_before numeric(24, 8) NOT NULL,
    quantity_after numeric(24, 8) NOT NULL,
    cost_basis_before numeric(24, 8) NOT NULL,
    cost_basis_after numeric(24, 8) NOT NULL,
    interest_cash_entry_id uuid NULL REFERENCES public.portfolio_cash_ledger_entries(id) ON DELETE RESTRICT,
    principal_cash_entry_id uuid NULL REFERENCES public.portfolio_cash_ledger_entries(id) ON DELETE RESTRICT,
    tax_cash_entry_id uuid NULL REFERENCES public.portfolio_cash_ledger_entries(id) ON DELETE RESTRICT,
    tax_source varchar(30),
    tax_reason varchar(1000),
    tax_evidence_reference varchar(1500),
    tax_recorded_at timestamptz,
    created_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uk_bond_payment_event_portfolio UNIQUE (event_id, portfolio_id),
    CONSTRAINT ck_bond_payment_event_portfolio_amounts CHECK (
        eligible_quantity >= 0 AND interest_amount >= 0
        AND principal_amortized_amount >= 0 AND principal_redeemed_amount >= 0
        AND realized_loss >= 0 AND gross_cash_amount >= 0
        AND calculated_ir >= 0 AND calculated_iof >= 0
        AND quantity_before >= 0 AND quantity_after >= 0
        AND cost_basis_before >= 0 AND cost_basis_after >= 0
        AND (actual_ir IS NULL OR actual_ir >= 0)
        AND (actual_iof IS NULL OR actual_iof >= 0)
    ),
    CONSTRAINT ck_bond_payment_event_tax_source CHECK (
        tax_source IS NULL OR tax_source IN ('BROKER_STATEMENT', 'BANK_STATEMENT', 'MANUAL', 'OTHER')
    )
);
CREATE INDEX ix_bond_payment_event_portfolios_owner
    ON public.bond_payment_event_portfolios (owner_id, portfolio_id, event_id);

CREATE TABLE public.bond_payment_event_lot_allocations (
    id uuid PRIMARY KEY,
    owner_id uuid NOT NULL REFERENCES public.app_users(id) ON DELETE RESTRICT,
    event_id uuid NOT NULL REFERENCES public.bond_payment_events(id) ON DELETE RESTRICT,
    portfolio_id uuid NOT NULL REFERENCES public.portfolios(id) ON DELETE RESTRICT,
    lot_before_id uuid NOT NULL REFERENCES public.investment_lots(id) ON DELETE RESTRICT,
    lot_after_id uuid NULL REFERENCES public.investment_lots(id) ON DELETE RESTRICT,
    eligible_quantity numeric(24, 8) NOT NULL,
    interest_amount numeric(24, 8) NOT NULL DEFAULT 0,
    principal_amortized_amount numeric(24, 8) NOT NULL DEFAULT 0,
    principal_redeemed_amount numeric(24, 8) NOT NULL DEFAULT 0,
    realized_loss numeric(24, 8) NOT NULL DEFAULT 0,
    quantity_before numeric(24, 8) NOT NULL,
    quantity_after numeric(24, 8) NOT NULL,
    cost_basis_before numeric(24, 8) NOT NULL,
    cost_basis_after numeric(24, 8) NOT NULL,
    holding_days integer NOT NULL,
    income_tax_rate numeric(9, 6) NOT NULL DEFAULT 0,
    iof_rate numeric(9, 6) NOT NULL DEFAULT 0,
    calculated_ir numeric(24, 8) NOT NULL DEFAULT 0,
    calculated_iof numeric(24, 8) NOT NULL DEFAULT 0,
    created_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uk_bond_payment_event_lot UNIQUE (event_id, lot_before_id),
    CONSTRAINT ck_bond_payment_event_lot_amounts CHECK (
        eligible_quantity > 0 AND interest_amount >= 0
        AND principal_amortized_amount >= 0 AND principal_redeemed_amount >= 0
        AND realized_loss >= 0 AND quantity_before > 0 AND quantity_after >= 0
        AND cost_basis_before >= 0 AND cost_basis_after >= 0
        AND holding_days >= 0 AND income_tax_rate BETWEEN 0 AND 1
        AND iof_rate BETWEEN 0 AND 1 AND calculated_ir >= 0 AND calculated_iof >= 0
    )
);
CREATE INDEX ix_bond_payment_event_lots_portfolio
    ON public.bond_payment_event_lot_allocations (owner_id, portfolio_id, event_id);

CREATE TABLE public.bond_payment_event_audit_history (
    id uuid PRIMARY KEY,
    owner_id uuid NOT NULL REFERENCES public.app_users(id) ON DELETE RESTRICT,
    event_id uuid NOT NULL REFERENCES public.bond_payment_events(id) ON DELETE RESTRICT,
    action varchar(40) NOT NULL,
    actor_id uuid NOT NULL REFERENCES public.app_users(id) ON DELETE RESTRICT,
    reason varchar(1000),
    before_state jsonb,
    after_state jsonb,
    created_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE INDEX ix_bond_payment_event_audit_owner
    ON public.bond_payment_event_audit_history (owner_id, event_id, created_at DESC);

CREATE TABLE public.bond_payment_event_tax_audit_history (
    id uuid PRIMARY KEY,
    owner_id uuid NOT NULL REFERENCES public.app_users(id) ON DELETE RESTRICT,
    event_id uuid NOT NULL REFERENCES public.bond_payment_events(id) ON DELETE RESTRICT,
    portfolio_id uuid NOT NULL REFERENCES public.portfolios(id) ON DELETE RESTRICT,
    actor_id uuid NOT NULL REFERENCES public.app_users(id) ON DELETE RESTRICT,
    source_type varchar(30) NOT NULL,
    reason varchar(1000) NOT NULL,
    evidence_reference varchar(1500),
    before_state jsonb NOT NULL,
    after_state jsonb NOT NULL,
    created_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT ck_bond_payment_tax_audit_source CHECK (
        source_type IN ('BROKER_STATEMENT', 'BANK_STATEMENT', 'MANUAL', 'OTHER')
    )
);
CREATE INDEX ix_bond_payment_event_tax_audit_owner
    ON public.bond_payment_event_tax_audit_history (owner_id, event_id, portfolio_id, created_at DESC);

ALTER TABLE public.investment_lots
    ADD COLUMN bond_payment_event_id uuid NULL
        REFERENCES public.bond_payment_events(id) ON DELETE RESTRICT;

CREATE INDEX ix_investment_lots_bond_payment_event
    ON public.investment_lots (bond_payment_event_id)
    WHERE bond_payment_event_id IS NOT NULL;

ALTER TABLE public.investment_lots
    DROP CONSTRAINT investment_lots_origin_check,
    DROP CONSTRAINT investment_lots_origin_transaction_check;

ALTER TABLE public.investment_lots
    ADD CONSTRAINT investment_lots_origin_check
        CHECK (origin IN ('PURCHASE', 'LEGACY_OPENING', 'SHORT_OPENING', 'CORPORATE_ACTION', 'BOND_PAYMENT')),
    ADD CONSTRAINT investment_lots_origin_transaction_check
        CHECK (
            (origin = 'PURCHASE'
                AND purchase_transaction_id IS NOT NULL
                AND short_opening_transaction_id IS NULL
                AND parent_lot_id IS NULL
                AND corporate_action_event_id IS NULL
                AND bond_payment_event_id IS NULL)
            OR (origin = 'LEGACY_OPENING'
                AND purchase_transaction_id IS NULL
                AND short_opening_transaction_id IS NULL
                AND parent_lot_id IS NULL
                AND corporate_action_event_id IS NULL
                AND bond_payment_event_id IS NULL)
            OR (origin = 'SHORT_OPENING'
                AND purchase_transaction_id IS NULL
                AND short_opening_transaction_id IS NOT NULL
                AND parent_lot_id IS NULL
                AND corporate_action_event_id IS NULL
                AND bond_payment_event_id IS NULL)
            OR (origin = 'CORPORATE_ACTION'
                AND purchase_transaction_id IS NULL
                AND short_opening_transaction_id IS NULL
                AND parent_lot_id IS NOT NULL
                AND corporate_action_event_id IS NOT NULL
                AND bond_payment_event_id IS NULL)
            OR (origin = 'BOND_PAYMENT'
                AND purchase_transaction_id IS NULL
                AND short_opening_transaction_id IS NULL
                AND parent_lot_id IS NOT NULL
                AND corporate_action_event_id IS NULL
                AND bond_payment_event_id IS NOT NULL)
        );
