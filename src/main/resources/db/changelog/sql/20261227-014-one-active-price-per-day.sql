-- Keep the newest active price per instrument and Sao Paulo market date.
-- Older duplicates remain in history as SUPERSEDED and are linked to the retained price.
WITH ranked AS (
    SELECT id,
           FIRST_VALUE(id) OVER (
               PARTITION BY instrument_id, (effective_at AT TIME ZONE 'America/Sao_Paulo')::date
               ORDER BY recorded_at DESC, id DESC
           ) AS retained_id,
           ROW_NUMBER() OVER (
               PARTITION BY instrument_id, (effective_at AT TIME ZONE 'America/Sao_Paulo')::date
               ORDER BY recorded_at DESC, id DESC
           ) AS position
    FROM public.instrument_prices
    WHERE status = 'ACTIVE'
)
UPDATE public.instrument_prices p
SET status = 'SUPERSEDED',
    superseded_by_price_id = ranked.retained_id
FROM ranked
WHERE p.id = ranked.id
  AND ranked.position > 1;

-- Record the migration-driven supersession in the immutable price audit history.
INSERT INTO public.instrument_price_audit_logs (
    id, instrument_price_id, action, actor, reason, occurred_at,
    previous_price, new_price, previous_effective_at, new_effective_at, related_price_id,
    metadata
)
SELECT
    gen_random_uuid(),
    previous.id,
    'CORRECTED',
    'SYSTEM_MIGRATION',
    'Older same-day active price superseded by the latest recorded snapshot',
    CURRENT_TIMESTAMP,
    previous.price,
    retained.price,
    previous.effective_at,
    retained.effective_at,
    retained.id,
    jsonb_build_object('migration', '20261227-016', 'rule', 'one-active-price-per-market-date')
FROM public.instrument_prices previous
JOIN public.instrument_prices retained
  ON retained.id = previous.superseded_by_price_id
WHERE previous.status = 'SUPERSEDED'
  AND previous.superseded_by_price_id IS NOT NULL
  AND NOT EXISTS (
      SELECT 1
      FROM public.instrument_price_audit_logs audit
      WHERE audit.instrument_price_id = previous.id
        AND audit.action = 'CORRECTED'
        AND audit.related_price_id = retained.id
  );

CREATE UNIQUE INDEX uk_instrument_prices_one_active_per_day
    ON public.instrument_prices (
        instrument_id,
        ((effective_at AT TIME ZONE 'America/Sao_Paulo')::date)
    )
    WHERE status = 'ACTIVE';
