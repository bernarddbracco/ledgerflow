CREATE OR REPLACE FUNCTION public.prevent_instrument_price_audit_mutation()
RETURNS trigger
LANGUAGE plpgsql
AS $$
BEGIN
    RAISE EXCEPTION 'instrument_price_audit_logs is append-only';
END;
$$;
