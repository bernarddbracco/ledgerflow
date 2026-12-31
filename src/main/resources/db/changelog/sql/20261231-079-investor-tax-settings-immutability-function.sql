CREATE OR REPLACE FUNCTION public.prevent_investor_tax_settings_mutation()
RETURNS trigger
LANGUAGE plpgsql
AS $$
BEGIN
    RAISE EXCEPTION 'Investor tax settings are append-only; create a new effective-dated version instead.';
END;
$$;

