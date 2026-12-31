CREATE TABLE public.portfolio_position_snapshot_staging (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    owner_id uuid NOT NULL REFERENCES public.app_users(id) ON DELETE CASCADE,
    portfolio_id uuid NOT NULL REFERENCES public.portfolios(id) ON DELETE CASCADE,
    run_id uuid NOT NULL REFERENCES public.portfolio_snapshot_recalculation_runs(id) ON DELETE CASCADE,
    instrument_id uuid NOT NULL REFERENCES public.investment_instruments(id) ON DELETE RESTRICT,
    reference_date date NOT NULL,
    snapshot_data jsonb NOT NULL,
    created_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uk_position_snapshot_staging_run_instrument_date
        UNIQUE (run_id, instrument_id, reference_date)
);

CREATE INDEX idx_position_snapshot_staging_run_order
    ON public.portfolio_position_snapshot_staging(run_id, instrument_id, reference_date);
