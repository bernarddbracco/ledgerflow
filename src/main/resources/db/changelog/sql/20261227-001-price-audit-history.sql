-- Incremental migration after the initial 17-table baseline.
ALTER TABLE public.instrument_prices
    ADD COLUMN IF NOT EXISTS status varchar(16) NOT NULL DEFAULT 'ACTIVE',
    ADD COLUMN IF NOT EXISTS superseded_by_price_id uuid NULL,
    ADD COLUMN IF NOT EXISTS voided_at timestamptz(6) NULL,
    ADD COLUMN IF NOT EXISTS void_reason varchar(500) NULL;

ALTER TABLE public.instrument_prices
    ADD CONSTRAINT instrument_prices_status_check
    CHECK (status IN ('ACTIVE', 'SUPERSEDED', 'VOIDED'));

ALTER TABLE public.instrument_prices
    ADD CONSTRAINT fk_instrument_prices_superseded_by
    FOREIGN KEY (superseded_by_price_id)
    REFERENCES public.instrument_prices(id);

ALTER TABLE public.instrument_prices
    DROP CONSTRAINT IF EXISTS uk_instrument_prices_source_effective;

CREATE UNIQUE INDEX IF NOT EXISTS uk_instrument_prices_active_source_effective
    ON public.instrument_prices (instrument_id, source, effective_at)
    WHERE status = 'ACTIVE';

CREATE TABLE IF NOT EXISTS public.instrument_price_audit_logs (
    id uuid PRIMARY KEY,
    instrument_price_id uuid NOT NULL
        REFERENCES public.instrument_prices(id) ON DELETE RESTRICT,
    action varchar(16) NOT NULL
        CHECK (action IN ('CREATED', 'CORRECTED', 'VOIDED')),
    actor varchar(150) NOT NULL,
    reason varchar(500) NOT NULL,
    occurred_at timestamptz(6) NOT NULL,
    previous_price numeric(24, 8) NULL,
    new_price numeric(24, 8) NULL,
    previous_effective_at timestamptz(6) NULL,
    new_effective_at timestamptz(6) NULL,
    related_price_id uuid NULL
        REFERENCES public.instrument_prices(id) ON DELETE RESTRICT,
    metadata jsonb NULL
);

-- Preserve a trace for prices that predate this audit feature. The original actor is
-- unknowable, so it is explicitly attributed to the rollout process.
INSERT INTO public.instrument_price_audit_logs (
    id, instrument_price_id, action, actor, reason, occurred_at,
    new_price, new_effective_at, metadata
)
SELECT
    gen_random_uuid(), p.id, 'CREATED', 'SYSTEM_MIGRATION',
    'Existing price snapshot imported during audit-history rollout',
    COALESCE(p.recorded_at, CURRENT_TIMESTAMP),
    p.price, p.effective_at,
    jsonb_build_object('migration', '20261227-003')
FROM public.instrument_prices p
WHERE NOT EXISTS (
    SELECT 1
    FROM public.instrument_price_audit_logs l
    WHERE l.instrument_price_id = p.id
      AND l.action = 'CREATED'
);

CREATE INDEX IF NOT EXISTS idx_price_audit_price_occurred
    ON public.instrument_price_audit_logs (instrument_price_id, occurred_at DESC);
