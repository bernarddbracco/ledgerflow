ALTER TABLE public.investment_transactions
    ADD COLUMN revision integer NOT NULL DEFAULT 1
        CHECK (revision > 0),
    ADD COLUMN projected_calculation_revision integer NOT NULL DEFAULT 0
        CHECK (projected_calculation_revision >= 0);

-- Mark transactions whose original outbox events were already projected before this rollout.
UPDATE public.investment_transactions transaction
SET projected_calculation_revision = 1
WHERE EXISTS (
    SELECT 1
    FROM public.processed_domain_events processed
    WHERE processed.event_type = 'investment.transaction.created'
      AND (processed.payload::jsonb -> 'data' ->> 'transactionId') = transaction.id::text
);

ALTER TABLE public.investment_lots
    ADD COLUMN calculation_revision integer NOT NULL DEFAULT 1
        CHECK (calculation_revision > 0),
    ADD COLUMN superseded_at timestamptz(6) NULL,
    ADD COLUMN baseline_lot_id uuid NULL
        REFERENCES public.investment_lots(id) ON DELETE RESTRICT;

ALTER TABLE public.investment_lots
    DROP CONSTRAINT investment_lots_purchase_transaction_id_key;

DROP INDEX IF EXISTS public.uk_investment_lots_short_opening_transaction;

CREATE UNIQUE INDEX uk_investment_lots_purchase_revision
    ON public.investment_lots(purchase_transaction_id, calculation_revision)
    WHERE purchase_transaction_id IS NOT NULL AND superseded_at IS NULL;

CREATE UNIQUE INDEX uk_investment_lots_short_opening_revision
    ON public.investment_lots(short_opening_transaction_id, calculation_revision)
    WHERE short_opening_transaction_id IS NOT NULL AND superseded_at IS NULL;

CREATE INDEX idx_investment_lots_active_fifo
    ON public.investment_lots(portfolio_id, instrument_id, acquisition_date, created_at, id)
    WHERE quantity_remaining > 0 AND superseded_at IS NULL;

ALTER TABLE public.investment_lot_allocations
    ADD COLUMN calculation_revision integer NOT NULL DEFAULT 1
        CHECK (calculation_revision > 0);

ALTER TABLE public.portfolio_positions
    ADD COLUMN calculation_version integer NOT NULL DEFAULT 1
        CHECK (calculation_version > 0);

CREATE TABLE public.investment_transaction_reprocessing_runs (
    id uuid PRIMARY KEY,
    investment_transaction_id uuid NOT NULL
        REFERENCES public.investment_transactions(id) ON DELETE RESTRICT,
    portfolio_id uuid NOT NULL REFERENCES public.portfolios(id) ON DELETE RESTRICT,
    instrument_id uuid NOT NULL REFERENCES public.investment_instruments(id) ON DELETE RESTRICT,
    transaction_revision integer NOT NULL CHECK (transaction_revision > 1),
    calculation_revision integer NOT NULL CHECK (calculation_revision > 1),
    status varchar(16) NOT NULL CHECK (status IN ('COMPLETED', 'FAILED')),
    from_trade_date date NOT NULL,
    completed_at timestamptz(6) NOT NULL,
    inconsistency_report jsonb NOT NULL DEFAULT '[]'::jsonb
);

CREATE INDEX idx_investment_transaction_reprocessing_history
    ON public.investment_transaction_reprocessing_runs(investment_transaction_id, completed_at DESC);
