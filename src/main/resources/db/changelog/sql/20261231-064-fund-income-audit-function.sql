CREATE OR REPLACE FUNCTION public.prevent_fund_income_event_audit_mutation()
RETURNS trigger
LANGUAGE plpgsql
AS $$
BEGIN
    RAISE EXCEPTION 'fund_income_event_audit_history is append-only';
END;
$$;
