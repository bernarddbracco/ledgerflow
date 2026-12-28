DROP TRIGGER IF EXISTS trg_accounts_default_institution ON public.accounts;

CREATE TRIGGER trg_accounts_default_institution
BEFORE INSERT OR UPDATE OF institution_id ON public.accounts
FOR EACH ROW
EXECUTE FUNCTION public.assign_default_account_institution();
