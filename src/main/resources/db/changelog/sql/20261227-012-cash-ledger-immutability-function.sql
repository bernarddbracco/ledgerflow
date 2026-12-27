CREATE OR REPLACE FUNCTION public.prevent_portfolio_cash_ledger_mutation()
RETURNS trigger
LANGUAGE plpgsql
AS $$
BEGIN
    RAISE EXCEPTION 'portfolio_cash_ledger_entries is append-only';
END;
$$;
