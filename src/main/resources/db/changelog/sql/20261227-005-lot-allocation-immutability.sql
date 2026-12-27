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
