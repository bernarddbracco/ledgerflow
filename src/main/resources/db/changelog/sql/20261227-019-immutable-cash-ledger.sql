-- Existing rows receive explicit migration provenance without UPDATE statements,
-- because the append-only trigger is already active from changesets 014/015.
ALTER TABLE public.portfolio_cash_ledger_entries
    ADD COLUMN actor varchar(150) NOT NULL DEFAULT 'SYSTEM_MIGRATION',
    ADD COLUMN reason varchar(500) NOT NULL DEFAULT
        'Existing cash ledger entry imported before actor and reason audit metadata';

-- Do not keep migration defaults for future application-created entries.
ALTER TABLE public.portfolio_cash_ledger_entries
    ALTER COLUMN actor DROP DEFAULT,
    ALTER COLUMN reason DROP DEFAULT;

-- Reuse the immutable-ledger guard installed by changeset 014.
-- Keep the trigger function definition in its own splitStatements=false changeset.
CREATE TRIGGER trg_portfolio_cash_ledger_no_truncate
BEFORE TRUNCATE ON public.portfolio_cash_ledger_entries
FOR EACH STATEMENT
EXECUTE FUNCTION public.prevent_portfolio_cash_ledger_mutation();
