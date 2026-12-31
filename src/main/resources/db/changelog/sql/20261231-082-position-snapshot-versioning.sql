-- Daily position snapshot versioning and recalculation audit foundation.
-- Existing position and cash source records remain authoritative. Current snapshots
-- are mutable projections; version rows are immutable historical records.

ALTER TABLE public.portfolio_position_snapshots
    ADD COLUMN purchase_amount numeric(24, 8) NOT NULL DEFAULT 0,
    ADD COLUMN sale_amount numeric(24, 8) NOT NULL DEFAULT 0,
    ADD COLUMN cash_distributions_received_amount numeric(24, 8) NOT NULL DEFAULT 0,
    ADD COLUMN quality_status varchar(16) NOT NULL DEFAULT 'PENDING',
    ADD COLUMN current_version_id uuid NULL;

ALTER TABLE public.portfolio_position_snapshots
    ADD CONSTRAINT ck_portfolio_position_snapshot_quality
    CHECK (quality_status IN ('COMPLETE', 'PARTIAL', 'PENDING', 'FAILED', 'STALE'));

CREATE TABLE public.portfolio_snapshot_recalculation_runs (
    id uuid PRIMARY KEY,
    owner_id uuid NOT NULL
        REFERENCES public.app_users(id) ON DELETE RESTRICT,
    portfolio_id uuid NULL
        REFERENCES public.portfolios(id) ON DELETE RESTRICT,
    reference_date_from date NOT NULL,
    reference_date_to date NOT NULL,
    reason varchar(500) NOT NULL,
    trigger_type varchar(32) NOT NULL
        CHECK (trigger_type IN (
            'SCHEDULED', 'MANUAL', 'BACKFILL', 'TRANSACTION_CORRECTION',
            'TRANSACTION_CANCELLATION', 'PRICE_CORRECTION', 'FX_CORRECTION',
            'CORPORATE_ACTION', 'RULE_CHANGE', 'ADMINISTRATIVE'
        )),
    status varchar(16) NOT NULL DEFAULT 'PENDING'
        CHECK (status IN ('PENDING', 'RUNNING', 'COMPLETED', 'FAILED')),
    started_at timestamptz(6) NULL,
    completed_at timestamptz(6) NULL,
    requested_by uuid NULL
        REFERENCES public.app_users(id) ON DELETE RESTRICT,
    affected_positions_count integer NOT NULL DEFAULT 0
        CHECK (affected_positions_count >= 0),
    created_versions_count integer NOT NULL DEFAULT 0
        CHECK (created_versions_count >= 0),
    error_details text NULL,
    calculation_version integer NOT NULL DEFAULT 1
        CHECK (calculation_version > 0),
    idempotency_key varchar(128) NULL,
    source_watermark jsonb NOT NULL DEFAULT '{}'::jsonb,
    created_at timestamptz(6) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at timestamptz(6) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT ck_portfolio_snapshot_recalculation_dates
        CHECK (reference_date_from <= reference_date_to),
    CONSTRAINT ck_portfolio_snapshot_recalculation_watermark
        CHECK (jsonb_typeof(source_watermark) = 'object')
);

CREATE UNIQUE INDEX uk_portfolio_snapshot_recalculation_idempotency
    ON public.portfolio_snapshot_recalculation_runs(owner_id, idempotency_key)
    WHERE idempotency_key IS NOT NULL;

CREATE INDEX idx_portfolio_snapshot_recalculation_owner_created
    ON public.portfolio_snapshot_recalculation_runs(owner_id, created_at DESC);

CREATE INDEX idx_portfolio_snapshot_recalculation_portfolio_period
    ON public.portfolio_snapshot_recalculation_runs(portfolio_id, reference_date_from, reference_date_to);

CREATE INDEX idx_portfolio_snapshot_recalculation_status
    ON public.portfolio_snapshot_recalculation_runs(status, created_at);

CREATE TABLE public.portfolio_position_snapshot_versions (
    id uuid PRIMARY KEY,
    portfolio_id uuid NOT NULL
        REFERENCES public.portfolios(id) ON DELETE RESTRICT,
    instrument_id uuid NOT NULL
        REFERENCES public.investment_instruments(id) ON DELETE RESTRICT,
    reference_date date NOT NULL,
    version_number integer NOT NULL CHECK (version_number > 0),
    snapshot_type varchar(16) NOT NULL
        CHECK (snapshot_type IN ('ORIGINAL', 'RESTATED')),
    quantity numeric(24, 8) NOT NULL,
    average_cost numeric(24, 8) NOT NULL,
    cost_basis numeric(24, 8) NOT NULL,
    closing_price numeric(24, 8) NULL,
    market_value numeric(24, 8) NULL,
    realized_pnl numeric(24, 8) NOT NULL DEFAULT 0,
    unrealized_pnl numeric(24, 8) NULL,
    purchase_amount numeric(24, 8) NOT NULL DEFAULT 0,
    sale_amount numeric(24, 8) NOT NULL DEFAULT 0,
    cash_distributions_received_amount numeric(24, 8) NOT NULL DEFAULT 0,
    currency varchar(3) NOT NULL,
    calculation_version integer NOT NULL CHECK (calculation_version > 0),
    recalculation_run_id uuid NULL
        REFERENCES public.portfolio_snapshot_recalculation_runs(id) ON DELETE RESTRICT,
    calculated_at timestamptz(6) NOT NULL,
    recorded_at timestamptz(6) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    supersedes_version_id uuid NULL,
    source_data_reference jsonb NOT NULL DEFAULT '{}'::jsonb,
    source_fingerprint varchar(64) NOT NULL,
    quality_status varchar(16) NOT NULL
        CHECK (quality_status IN ('COMPLETE', 'PARTIAL', 'PENDING', 'FAILED', 'STALE')),
    price_reference_id uuid NULL,
    price_source varchar(40) NULL,
    price_value numeric(24, 8) NULL,
    price_currency varchar(3) NULL,
    price_effective_at timestamptz(6) NULL,
    price_recorded_at timestamptz(6) NULL,
    fx_reference_id uuid NULL,
    fx_source varchar(40) NULL,
    fx_rate numeric(24, 12) NULL,
    fx_from_currency varchar(3) NULL,
    fx_to_currency varchar(3) NULL,
    fx_effective_at timestamptz(6) NULL,
    fx_recorded_at timestamptz(6) NULL,
    CONSTRAINT uk_portfolio_position_snapshot_version_number
        UNIQUE (portfolio_id, instrument_id, reference_date, version_number),
    CONSTRAINT uk_portfolio_position_snapshot_version_identity
        UNIQUE (id, portfolio_id, instrument_id, reference_date),
    CONSTRAINT ck_portfolio_position_snapshot_source_reference
        CHECK (jsonb_typeof(source_data_reference) = 'object'),
    CONSTRAINT ck_portfolio_position_snapshot_source_fingerprint
        CHECK (length(source_fingerprint) = 64),
    CONSTRAINT ck_portfolio_position_snapshot_version_lineage
        CHECK (
            (snapshot_type = 'ORIGINAL' AND supersedes_version_id IS NULL)
            OR (snapshot_type = 'RESTATED' AND supersedes_version_id IS NOT NULL)
        ),
    CONSTRAINT fk_portfolio_position_snapshot_version_supersedes
        FOREIGN KEY (supersedes_version_id, portfolio_id, instrument_id, reference_date)
        REFERENCES public.portfolio_position_snapshot_versions(id, portfolio_id, instrument_id, reference_date)
        ON DELETE RESTRICT
);

CREATE UNIQUE INDEX uk_portfolio_position_snapshot_original
    ON public.portfolio_position_snapshot_versions(portfolio_id, instrument_id, reference_date)
    WHERE snapshot_type = 'ORIGINAL';

CREATE INDEX idx_portfolio_position_snapshot_versions_history
    ON public.portfolio_position_snapshot_versions(portfolio_id, instrument_id, reference_date, version_number DESC);

CREATE INDEX idx_portfolio_position_snapshot_versions_run
    ON public.portfolio_position_snapshot_versions(recalculation_run_id)
    WHERE recalculation_run_id IS NOT NULL;

CREATE INDEX idx_portfolio_position_snapshot_versions_recorded
    ON public.portfolio_position_snapshot_versions(recorded_at DESC);

ALTER TABLE public.portfolio_position_snapshots
    ADD CONSTRAINT fk_portfolio_position_snapshot_current_version
    FOREIGN KEY (current_version_id, portfolio_id, instrument_id, reference_date)
    REFERENCES public.portfolio_position_snapshot_versions(id, portfolio_id, instrument_id, reference_date)
    ON DELETE RESTRICT;

CREATE OR REPLACE FUNCTION public.prevent_portfolio_position_snapshot_version_mutation()
RETURNS trigger
LANGUAGE plpgsql
AS $$
BEGIN
    RAISE EXCEPTION 'portfolio_position_snapshot_versions is append-only';
END;
$$;

CREATE TRIGGER trg_portfolio_position_snapshot_versions_append_only
BEFORE UPDATE OR DELETE ON public.portfolio_position_snapshot_versions
FOR EACH ROW EXECUTE FUNCTION public.prevent_portfolio_position_snapshot_version_mutation();

CREATE TRIGGER trg_portfolio_position_snapshot_versions_no_truncate
BEFORE TRUNCATE ON public.portfolio_position_snapshot_versions
FOR EACH STATEMENT EXECUTE FUNCTION public.prevent_portfolio_position_snapshot_version_mutation();
