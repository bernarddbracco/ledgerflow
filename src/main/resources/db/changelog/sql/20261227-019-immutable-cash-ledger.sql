ALTER TABLE public.portfolio_cash_ledger_entries
    ADD COLUMN actor varchar(150),
    ADD COLUMN reason varchar(500);

UPDATE public.portfolio_cash_ledger_entries
SET actor = 'SYSTEM_MIGRATION',
    reason = 'Existing cash ledger entry imported before actor and reason audit metadata'
WHERE actor IS NULL OR reason IS NULL;

ALTER TABLE public.portfolio_cash_ledger_entries
    ALTER COLUMN actor SET NOT NULL,
    ALTER COLUMN reason SET NOT NULL;

CREATE OR REPLACE FUNCTION public.reject_portfolio_cash_ledger_mutation()
RETURNS trigger
LANGUAGE plpgsql
AS $$
BEGIN
    RAISE EXCEPTION 'Portfolio cash ledger is append-only; corrections must use compensating entries';
END;
$$;

CREATE TRIGGER trg_portfolio_cash_ledger_append_only
BEFORE UPDATE OR DELETE ON public.portfolio_cash_ledger_entries
FOR EACH ROW
EXECUTE FUNCTION public.reject_portfolio_cash_ledger_mutation();

CREATE TRIGGER trg_portfolio_cash_ledger_no_truncate
BEFORE TRUNCATE ON public.portfolio_cash_ledger_entries
FOR EACH STATEMENT
EXECUTE FUNCTION public.reject_portfolio_cash_ledger_mutation();
