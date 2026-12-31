CREATE TABLE public.portfolio_snapshot_price_invalidations (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    owner_id uuid NOT NULL REFERENCES public.app_users(id) ON DELETE CASCADE,
    portfolio_id uuid NOT NULL REFERENCES public.portfolios(id) ON DELETE CASCADE,
    instrument_id uuid NOT NULL REFERENCES public.investment_instruments(id) ON DELETE RESTRICT,
    earliest_reference_date date NOT NULL,
    latest_price_reference_date date NOT NULL,
    source_price_id uuid,
    price_source varchar(40) NOT NULL,
    reason varchar(500) NOT NULL,
    status varchar(16) NOT NULL DEFAULT 'PENDING',
    recalculation_run_id uuid REFERENCES public.portfolio_snapshot_recalculation_runs(id) ON DELETE RESTRICT,
    created_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uk_snapshot_price_invalidation_scope
        UNIQUE (owner_id, portfolio_id, instrument_id),
    CONSTRAINT ck_snapshot_price_invalidation_status
        CHECK (status IN ('PENDING', 'COMPLETED'))
);

CREATE INDEX idx_snapshot_price_invalidations_owner_portfolio_status
    ON public.portfolio_snapshot_price_invalidations(owner_id, portfolio_id, status);

CREATE INDEX idx_snapshot_price_invalidations_instrument_date
    ON public.portfolio_snapshot_price_invalidations(instrument_id, earliest_reference_date);
