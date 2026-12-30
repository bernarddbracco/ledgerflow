-- Contract term edits are auditable without changing purchase economics or FIFO allocations.
ALTER TABLE public.investment_lots
    ADD COLUMN contracted_rate_unit varchar(40);

ALTER TABLE public.investment_lots
    ADD CONSTRAINT investment_lots_contracted_rate_unit_check
    CHECK (
        (contracted_rate IS NULL AND contracted_rate_unit IS NULL)
        OR (contracted_rate IS NOT NULL AND contracted_rate_unit IS NOT NULL AND contracted_rate_unit IN (
            'PERCENTAGE_POINTS_PER_YEAR', 'PERCENTAGE_OF_INDEX'
        ))
    );

ALTER TABLE public.investment_lots
    ADD CONSTRAINT investment_lots_day_count_check
    CHECK (day_count_convention IS NULL OR day_count_convention IN (
        'ACT_365', 'ACT_360', 'BUSINESS_252', 'THIRTY_360'
    ));

ALTER TABLE public.investment_lots
    ADD CONSTRAINT investment_lots_amortization_check
    CHECK (amortization_type IS NULL OR amortization_type IN (
        'BULLET', 'PERIODIC_INTEREST', 'PRICE', 'SAC', 'CUSTOM'
    ));

CREATE TABLE public.investment_lot_terms_audit_logs (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    investment_lot_id uuid NOT NULL REFERENCES public.investment_lots(id),
    changed_by_user_id uuid NOT NULL REFERENCES public.app_users(id),
    previous_terms jsonb NOT NULL,
    new_terms jsonb NOT NULL,
    changed_at timestamptz(6) NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX idx_investment_lot_terms_audit_lot
    ON public.investment_lot_terms_audit_logs (investment_lot_id, changed_at DESC);
