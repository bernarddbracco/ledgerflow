CREATE OR REPLACE FUNCTION public.prevent_fund_income_event_audit_mutation()
RETURNS trigger
LANGUAGE plpgsql
AS $$
BEGIN
    RAISE EXCEPTION 'fund_income_event_audit_history is append-only';
END;
$$;

CREATE OR REPLACE FUNCTION public.prevent_fund_income_event_record_mutation()
RETURNS trigger
LANGUAGE plpgsql
AS $$
BEGIN
    RAISE EXCEPTION 'fund income event records and lot allocations are append-only';
END;
$$;
