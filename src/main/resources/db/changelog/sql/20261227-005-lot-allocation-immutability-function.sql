CREATE OR REPLACE FUNCTION public.prevent_investment_lot_allocation_mutation()
RETURNS trigger
LANGUAGE plpgsql
AS $$
BEGIN
    RAISE EXCEPTION 'Investment lot allocations are immutable';
END;
$$;
