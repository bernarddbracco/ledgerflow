ALTER TABLE public.investment_lots
    ADD COLUMN short_opening_transaction_id uuid NULL
        REFERENCES public.investment_transactions(id) ON DELETE RESTRICT;

ALTER TABLE public.investment_lots
    DROP CONSTRAINT investment_lots_origin_check,
    DROP CONSTRAINT investment_lots_origin_transaction_check;

ALTER TABLE public.investment_lots
    ADD CONSTRAINT investment_lots_origin_check
        CHECK (origin IN ('PURCHASE', 'LEGACY_OPENING', 'SHORT_OPENING')),
    ADD CONSTRAINT investment_lots_origin_transaction_check
        CHECK (
            (origin = 'PURCHASE'
                AND purchase_transaction_id IS NOT NULL
                AND short_opening_transaction_id IS NULL)
            OR (origin = 'LEGACY_OPENING'
                AND purchase_transaction_id IS NULL
                AND short_opening_transaction_id IS NULL)
            OR (origin = 'SHORT_OPENING'
                AND purchase_transaction_id IS NULL
                AND short_opening_transaction_id IS NOT NULL)
        );

CREATE UNIQUE INDEX uk_investment_lots_short_opening_transaction
    ON public.investment_lots(short_opening_transaction_id)
    WHERE short_opening_transaction_id IS NOT NULL;
