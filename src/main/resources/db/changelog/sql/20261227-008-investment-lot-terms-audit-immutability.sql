CREATE OR REPLACE FUNCTION public.prevent_investment_lot_terms_audit_mutation()
RETURNS trigger
LANGUAGE plpgsql
AS $$
BEGIN
    RAISE EXCEPTION 'Investment lot terms audit logs are immutable';
END;
$$;

CREATE TRIGGER trg_investment_lot_terms_audit_immutable
BEFORE UPDATE OR DELETE ON public.investment_lot_terms_audit_logs
FOR EACH ROW
EXECUTE FUNCTION public.prevent_investment_lot_terms_audit_mutation();
