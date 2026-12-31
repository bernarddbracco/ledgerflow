CREATE OR REPLACE FUNCTION public.prevent_bond_payment_event_mutation()
RETURNS trigger
LANGUAGE plpgsql
AS $$
BEGIN
    RAISE EXCEPTION 'Bond payment event source and audit history are append-only';
END;
$$;
