CREATE TRIGGER trg_capital_flow_events_no_update_delete
BEFORE UPDATE OR DELETE ON public.capital_flow_events
FOR EACH ROW
EXECUTE FUNCTION public.prevent_capital_flow_event_mutation();

CREATE TRIGGER trg_capital_flow_events_no_truncate
BEFORE TRUNCATE ON public.capital_flow_events
FOR EACH STATEMENT
EXECUTE FUNCTION public.prevent_capital_flow_event_mutation();