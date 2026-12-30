DROP TRIGGER IF EXISTS trg_instrument_price_audit_append_only
    ON public.instrument_price_audit_logs;

CREATE TRIGGER trg_instrument_price_audit_append_only
BEFORE UPDATE OR DELETE ON public.instrument_price_audit_logs
FOR EACH ROW EXECUTE FUNCTION public.prevent_instrument_price_audit_mutation();
