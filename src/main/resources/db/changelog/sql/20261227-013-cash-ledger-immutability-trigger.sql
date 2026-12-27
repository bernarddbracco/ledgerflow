CREATE TRIGGER trg_portfolio_cash_ledger_append_only
BEFORE UPDATE OR DELETE ON public.portfolio_cash_ledger_entries
FOR EACH ROW EXECUTE FUNCTION public.prevent_portfolio_cash_ledger_mutation();
