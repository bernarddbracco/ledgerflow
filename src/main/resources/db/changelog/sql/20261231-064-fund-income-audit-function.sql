CREATE OR REPLACE FUNCTION public.prevent_fund_income_event_record_mutation()
RETURNS trigger
LANGUAGE plpgsql
AS $$
BEGIN
    RAISE EXCEPTION 'fund income event audit and source records are append-only';
END;
$$;
