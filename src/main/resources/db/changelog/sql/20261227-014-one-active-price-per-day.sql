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

CREATE UNIQUE INDEX uk_instrument_prices_one_active_per_day
    ON public.instrument_prices (
        instrument_id,
        ((effective_at AT TIME ZONE 'America/Sao_Paulo')::date)
    )
    WHERE status = 'ACTIVE';
