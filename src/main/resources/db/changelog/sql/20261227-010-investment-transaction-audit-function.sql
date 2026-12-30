CREATE OR REPLACE FUNCTION public.prevent_investment_transaction_audit_mutation()
RETURNS trigger
LANGUAGE plpgsql
AS $$
BEGIN
    RAISE EXCEPTION 'investment_transaction_audit_logs is append-only';
END;
$$;
