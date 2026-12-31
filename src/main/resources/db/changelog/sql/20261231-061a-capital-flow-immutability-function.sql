CREATE OR REPLACE FUNCTION public.prevent_capital_flow_event_mutation()
RETURNS trigger
LANGUAGE plpgsql
AS $$
BEGIN
    RAISE EXCEPTION 'capital_flow_events is append-only';
END;
$$;