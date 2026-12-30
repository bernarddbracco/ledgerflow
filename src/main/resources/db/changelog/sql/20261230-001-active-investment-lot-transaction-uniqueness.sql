-- Reprocessing supersedes prior lot rows and creates replacement lots for the same
-- source transaction. Uniqueness must therefore apply only to active lots.
ALTER TABLE public.investment_lots
    DROP CONSTRAINT IF EXISTS investment_lots_purchase_transaction_id_key;

ALTER TABLE public.investment_lots
    DROP CONSTRAINT IF EXISTS investment_lots_short_opening_transaction_id_key;

CREATE UNIQUE INDEX IF NOT EXISTS uk_investment_lots_active_purchase_transaction
    ON public.investment_lots (purchase_transaction_id)
    WHERE purchase_transaction_id IS NOT NULL AND superseded_at IS NULL;

CREATE UNIQUE INDEX IF NOT EXISTS uk_investment_lots_active_short_opening_transaction
    ON public.investment_lots (short_opening_transaction_id)
    WHERE short_opening_transaction_id IS NOT NULL AND superseded_at IS NULL;
