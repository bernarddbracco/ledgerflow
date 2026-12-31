CREATE TABLE public.listed_asset_corporate_actions (
    id uuid PRIMARY KEY,
    owner_id uuid NOT NULL REFERENCES public.app_users(id) ON DELETE RESTRICT,
    instrument_id uuid NOT NULL REFERENCES public.investment_instruments(id) ON DELETE RESTRICT,
    event_type varchar(40) NOT NULL
        CHECK (event_type IN (
            'DIVIDEND', 'JCP', 'BONUS_SHARES', 'BONUS_CASH',
            'SUBSCRIPTION_RIGHT', 'SPLIT', 'REVERSE_SPLIT', 'CAPITAL_REDUCTION'
        )),
    nickname varchar(200) NOT NULL,
    announced_date date NULL,
    date_com date NOT NULL,
    ex_date date NOT NULL,
    payment_date date NULL,
    currency varchar(3) NOT NULL,
    amount_per_unit numeric(24, 8) NULL,
    tax_per_unit numeric(24, 8) NOT NULL DEFAULT 0,
    quantity_factor numeric(24, 12) NULL,
    subscription_price_per_unit numeric(24, 8) NULL,
    idempotency_key varchar(120) NOT NULL,
    request_fingerprint varchar(64) NOT NULL,
    created_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT ck_listed_asset_corporate_actions_dates
        CHECK (date_com < ex_date AND (payment_date IS NULL OR payment_date >= ex_date)),
    CONSTRAINT ck_listed_asset_corporate_actions_tax
        CHECK (tax_per_unit >= 0),
    CONSTRAINT ck_listed_asset_corporate_actions_amount
        CHECK (
            (event_type IN ('DIVIDEND', 'JCP', 'BONUS_CASH', 'CAPITAL_REDUCTION')
                AND amount_per_unit IS NOT NULL AND amount_per_unit > 0)
            OR
            (event_type IN ('BONUS_SHARES', 'SPLIT', 'REVERSE_SPLIT', 'SUBSCRIPTION_RIGHT')
                AND quantity_factor IS NOT NULL AND quantity_factor > 0)
        ),
    CONSTRAINT ck_listed_asset_corporate_actions_factor
        CHECK (
            (event_type NOT IN ('BONUS_SHARES', 'SPLIT') OR quantity_factor > 1)
            AND (event_type <> 'REVERSE_SPLIT' OR quantity_factor < 1)
            AND (event_type <> 'SUBSCRIPTION_RIGHT'
                OR (subscription_price_per_unit IS NOT NULL AND subscription_price_per_unit > 0))
        ),
    CONSTRAINT uk_listed_asset_corporate_actions_owner_idempotency
        UNIQUE (owner_id, idempotency_key),
    CONSTRAINT uk_listed_asset_corporate_actions_owner_fingerprint
        UNIQUE (owner_id, request_fingerprint)
);

CREATE INDEX ix_listed_asset_corporate_actions_instrument_date
    ON public.listed_asset_corporate_actions (instrument_id, ex_date, created_at);

CREATE INDEX ix_listed_asset_corporate_actions_owner_date
    ON public.listed_asset_corporate_actions (owner_id, ex_date DESC);

CREATE TABLE public.listed_asset_corporate_action_portfolios (
    id uuid PRIMARY KEY,
    event_id uuid NOT NULL REFERENCES public.listed_asset_corporate_actions(id) ON DELETE RESTRICT,
    owner_id uuid NOT NULL REFERENCES public.app_users(id) ON DELETE RESTRICT,
    portfolio_id uuid NOT NULL REFERENCES public.portfolios(id) ON DELETE RESTRICT,
    eligible_quantity numeric(24, 8) NOT NULL,
    rights_quantity numeric(24, 8) NOT NULL DEFAULT 0,
    gross_amount numeric(24, 8) NOT NULL DEFAULT 0,
    tax_amount numeric(24, 8) NOT NULL DEFAULT 0,
    net_amount numeric(24, 8) NOT NULL DEFAULT 0,
    quantity_before numeric(24, 8) NOT NULL DEFAULT 0,
    quantity_after numeric(24, 8) NOT NULL DEFAULT 0,
    cost_basis_before numeric(24, 8) NOT NULL DEFAULT 0,
    cost_basis_after numeric(24, 8) NOT NULL DEFAULT 0,
    cash_entry_id uuid NULL REFERENCES public.portfolio_cash_ledger_entries(id) ON DELETE RESTRICT,
    tax_cash_entry_id uuid NULL REFERENCES public.portfolio_cash_ledger_entries(id) ON DELETE RESTRICT,
    created_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uk_listed_asset_corporate_action_portfolio UNIQUE (event_id, portfolio_id),
    CONSTRAINT ck_listed_asset_corporate_action_portfolio_amounts
        CHECK (eligible_quantity >= 0 AND rights_quantity >= 0
            AND gross_amount >= 0 AND tax_amount >= 0 AND net_amount >= 0
            AND quantity_before >= 0 AND quantity_after >= 0
            AND cost_basis_before >= 0 AND cost_basis_after >= 0)
);

CREATE INDEX ix_listed_asset_corporate_action_portfolios_owner
    ON public.listed_asset_corporate_action_portfolios (owner_id, portfolio_id, event_id);

CREATE TABLE public.listed_asset_corporate_action_lot_allocations (
    id uuid PRIMARY KEY,
    event_id uuid NOT NULL REFERENCES public.listed_asset_corporate_actions(id) ON DELETE RESTRICT,
    portfolio_id uuid NOT NULL REFERENCES public.portfolios(id) ON DELETE RESTRICT,
    lot_before_id uuid NOT NULL REFERENCES public.investment_lots(id) ON DELETE RESTRICT,
    lot_after_id uuid NULL REFERENCES public.investment_lots(id) ON DELETE RESTRICT,
    eligible_quantity numeric(24, 8) NOT NULL,
    gross_amount numeric(24, 8) NOT NULL DEFAULT 0,
    tax_amount numeric(24, 8) NOT NULL DEFAULT 0,
    quantity_before numeric(24, 8) NOT NULL,
    quantity_after numeric(24, 8) NOT NULL,
    cost_basis_before numeric(24, 8) NOT NULL,
    cost_basis_after numeric(24, 8) NOT NULL,
    calculation_revision integer NOT NULL,
    created_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT ck_listed_asset_corporate_action_lot_amounts
        CHECK (eligible_quantity >= 0 AND gross_amount >= 0 AND tax_amount >= 0
            AND quantity_before >= 0 AND quantity_after >= 0
            AND cost_basis_before >= 0 AND cost_basis_after >= 0),
    CONSTRAINT uk_listed_asset_corporate_action_lot_revision
        UNIQUE (event_id, lot_before_id, calculation_revision)
);

CREATE INDEX ix_listed_asset_corporate_action_lots_event
    ON public.listed_asset_corporate_action_lot_allocations (event_id, portfolio_id, created_at);

CREATE TABLE public.listed_asset_corporate_action_audit_history (
    id uuid PRIMARY KEY,
    owner_id uuid NOT NULL REFERENCES public.app_users(id) ON DELETE RESTRICT,
    event_id uuid NOT NULL REFERENCES public.listed_asset_corporate_actions(id) ON DELETE RESTRICT,
    action varchar(50) NOT NULL,
    actor_id uuid NOT NULL REFERENCES public.app_users(id) ON DELETE RESTRICT,
    reason varchar(1000) NULL,
    before_state jsonb NULL,
    after_state jsonb NOT NULL,
    created_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX ix_listed_asset_corporate_action_audit_event
    ON public.listed_asset_corporate_action_audit_history (event_id, created_at);

CREATE TABLE public.listed_asset_subscription_exercises (
    id uuid PRIMARY KEY,
    owner_id uuid NOT NULL REFERENCES public.app_users(id) ON DELETE RESTRICT,
    event_id uuid NOT NULL REFERENCES public.listed_asset_corporate_actions(id) ON DELETE RESTRICT,
    portfolio_id uuid NOT NULL REFERENCES public.portfolios(id) ON DELETE RESTRICT,
    quantity numeric(24, 8) NOT NULL,
    unit_price numeric(24, 8) NOT NULL,
    gross_amount numeric(24, 8) NOT NULL,
    fees numeric(24, 8) NOT NULL DEFAULT 0,
    investment_transaction_id uuid NULL REFERENCES public.investment_transactions(id) ON DELETE RESTRICT,
    cash_entry_id uuid NULL REFERENCES public.portfolio_cash_ledger_entries(id) ON DELETE RESTRICT,
    idempotency_key varchar(120) NOT NULL,
    request_fingerprint varchar(64) NOT NULL,
    created_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uk_listed_asset_subscription_exercise_idempotency
        UNIQUE (owner_id, idempotency_key),
    CONSTRAINT uk_listed_asset_subscription_exercise_fingerprint
        UNIQUE (owner_id, request_fingerprint),
    CONSTRAINT ck_listed_asset_subscription_exercise_amounts
        CHECK (quantity > 0 AND unit_price > 0 AND gross_amount > 0 AND fees >= 0)
);

CREATE INDEX ix_listed_asset_subscription_exercises_event
    ON public.listed_asset_subscription_exercises (event_id, portfolio_id, created_at);

ALTER TABLE public.investment_lots
    ADD COLUMN parent_lot_id uuid NULL REFERENCES public.investment_lots(id) ON DELETE RESTRICT,
    ADD COLUMN corporate_action_event_id uuid NULL
        REFERENCES public.listed_asset_corporate_actions(id) ON DELETE RESTRICT;

CREATE INDEX ix_investment_lots_parent_lot
    ON public.investment_lots (parent_lot_id)
    WHERE parent_lot_id IS NOT NULL;

CREATE INDEX ix_investment_lots_corporate_action
    ON public.investment_lots (corporate_action_event_id)
    WHERE corporate_action_event_id IS NOT NULL;

ALTER TABLE public.investment_lots
    DROP CONSTRAINT investment_lots_origin_check,
    DROP CONSTRAINT investment_lots_origin_transaction_check;

ALTER TABLE public.investment_lots
    ADD CONSTRAINT investment_lots_origin_check
        CHECK (origin IN ('PURCHASE', 'LEGACY_OPENING', 'SHORT_OPENING', 'CORPORATE_ACTION')),
    ADD CONSTRAINT investment_lots_origin_transaction_check
        CHECK (
            (origin = 'PURCHASE'
                AND purchase_transaction_id IS NOT NULL
                AND short_opening_transaction_id IS NULL
                AND parent_lot_id IS NULL
                AND corporate_action_event_id IS NULL)
            OR (origin = 'LEGACY_OPENING'
                AND purchase_transaction_id IS NULL
                AND short_opening_transaction_id IS NULL
                AND parent_lot_id IS NULL
                AND corporate_action_event_id IS NULL)
            OR (origin = 'SHORT_OPENING'
                AND purchase_transaction_id IS NULL
                AND short_opening_transaction_id IS NOT NULL
                AND parent_lot_id IS NULL
                AND corporate_action_event_id IS NULL)
            OR (origin = 'CORPORATE_ACTION'
                AND purchase_transaction_id IS NULL
                AND short_opening_transaction_id IS NULL
                AND parent_lot_id IS NOT NULL
                AND corporate_action_event_id IS NOT NULL)
        );
