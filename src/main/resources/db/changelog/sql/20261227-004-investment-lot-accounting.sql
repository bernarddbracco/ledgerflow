-- Lot accounting foundation. Existing position balances are preserved as opening lots;
-- historical transactions are not reconstructed because their complete lot allocations are unknown.

ALTER TABLE public.portfolios
    ADD COLUMN default_lot_allocation_method varchar(20) NOT NULL DEFAULT 'FIFO';

ALTER TABLE public.portfolios
    ADD CONSTRAINT portfolios_lot_allocation_method_check
    CHECK (default_lot_allocation_method IN ('FIFO'));

ALTER TABLE public.investment_transactions
    ADD COLUMN allocation_method varchar(20);

ALTER TABLE public.investment_transactions
    ADD CONSTRAINT investment_transactions_allocation_method_check
    CHECK (allocation_method IS NULL OR allocation_method IN ('FIFO'));

CREATE TABLE public.investment_lots (
    id uuid PRIMARY KEY,
    owner_id uuid NOT NULL REFERENCES public.app_users(id),
    portfolio_id uuid NOT NULL REFERENCES public.portfolios(id),
    instrument_id uuid NOT NULL REFERENCES public.investment_instruments(id),
    purchase_transaction_id uuid NULL UNIQUE REFERENCES public.investment_transactions(id),
    origin varchar(24) NOT NULL,
    acquisition_date date NOT NULL,
    quantity_original numeric(24, 8) NOT NULL,
    quantity_remaining numeric(24, 8) NOT NULL,
    original_cost_basis numeric(24, 8) NOT NULL,
    remaining_cost_basis numeric(24, 8) NOT NULL,
    acquisition_unit_price numeric(24, 8) NOT NULL,
    indexer varchar(30) NULL,
    contracted_rate numeric(18, 10) NULL,
    maturity_date date NULL,
    day_count_convention varchar(30) NULL,
    amortization_type varchar(30) NULL,
    created_at timestamptz(6) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at timestamptz(6) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT investment_lots_origin_check
        CHECK (origin IN ('PURCHASE', 'LEGACY_OPENING')),
    CONSTRAINT investment_lots_origin_transaction_check
        CHECK (
            (origin = 'PURCHASE' AND purchase_transaction_id IS NOT NULL)
            OR (origin = 'LEGACY_OPENING' AND purchase_transaction_id IS NULL)
        ),
    CONSTRAINT investment_lots_quantity_check
        CHECK (
            quantity_original > 0
            AND quantity_remaining >= 0
            AND quantity_remaining <= quantity_original
        ),
    CONSTRAINT investment_lots_cost_check
        CHECK (original_cost_basis >= 0 AND remaining_cost_basis >= 0),
    CONSTRAINT investment_lots_terms_check
        CHECK (maturity_date IS NULL OR maturity_date >= acquisition_date)
);

CREATE INDEX idx_investment_lots_fifo
    ON public.investment_lots (portfolio_id, instrument_id, acquisition_date, created_at, id)
    WHERE quantity_remaining > 0;

CREATE TABLE public.investment_lot_allocations (
    id uuid PRIMARY KEY,
    investment_transaction_id uuid NOT NULL REFERENCES public.investment_transactions(id),
    investment_lot_id uuid NOT NULL REFERENCES public.investment_lots(id),
    allocation_method varchar(20) NOT NULL,
    quantity numeric(24, 8) NOT NULL,
    allocated_cost_basis numeric(24, 8) NOT NULL,
    created_at timestamptz(6) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT investment_lot_allocations_method_check CHECK (allocation_method IN ('FIFO')),
    CONSTRAINT investment_lot_allocations_quantity_check CHECK (quantity > 0),
    CONSTRAINT investment_lot_allocations_cost_check CHECK (allocated_cost_basis >= 0),
    CONSTRAINT uk_investment_lot_allocation_transaction_lot
        UNIQUE (investment_transaction_id, investment_lot_id)
);

CREATE INDEX idx_investment_lot_allocations_lot
    ON public.investment_lot_allocations (investment_lot_id);

-- Preserve the current consolidated balance and cost basis without fabricating historical terms.
INSERT INTO public.investment_lots (
    id, owner_id, portfolio_id, instrument_id, origin, acquisition_date,
    quantity_original, quantity_remaining, original_cost_basis, remaining_cost_basis,
    acquisition_unit_price, created_at, updated_at
)
SELECT
    gen_random_uuid(), p.owner_id, pp.portfolio_id, pp.instrument_id, 'LEGACY_OPENING',
    pp.created_at::date, pp.quantity, pp.quantity, pp.cost_basis, pp.cost_basis,
    pp.average_cost, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP
FROM public.portfolio_positions pp
JOIN public.portfolios p ON p.id = pp.portfolio_id
WHERE pp.quantity > 0;

CREATE OR REPLACE FUNCTION public.prevent_investment_lot_allocation_mutation()
RETURNS trigger
LANGUAGE plpgsql
AS $$
BEGIN
    RAISE EXCEPTION 'Investment lot allocations are immutable';
END;
$$;

CREATE TRIGGER trg_investment_lot_allocations_immutable
BEFORE UPDATE OR DELETE ON public.investment_lot_allocations
FOR EACH ROW
EXECUTE FUNCTION public.prevent_investment_lot_allocation_mutation();
