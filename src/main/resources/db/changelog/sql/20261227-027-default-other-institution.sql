-- Ensure every environment has the fallback institution, without duplicating an existing catalog row.
INSERT INTO public.financial_institutions
    (catalog_key, compe_code, ispb, short_name, name, participates_compe, catalog_source, active, created_at)
VALUES
    ('OTHER', NULL, NULL, 'Outra instituição', 'Outra instituição (cadastro não listado)', FALSE, 'INTERNAL', TRUE, NOW())
ON CONFLICT (catalog_key) DO NOTHING;

-- Database-level fallback for account inserts that omit an institution.
CREATE OR REPLACE FUNCTION public.assign_default_account_institution()
RETURNS TRIGGER
LANGUAGE plpgsql
AS $$
BEGIN
    IF NEW.institution_id IS NULL THEN
        SELECT id
          INTO NEW.institution_id
          FROM public.financial_institutions
         WHERE catalog_key = 'OTHER'
           AND active = TRUE;

        IF NEW.institution_id IS NULL THEN
            RAISE EXCEPTION 'Fallback financial institution OTHER is missing or inactive';
        END IF;
    END IF;

    RETURN NEW;
END;
$$;

DROP TRIGGER IF EXISTS trg_accounts_default_institution ON public.accounts;

CREATE TRIGGER trg_accounts_default_institution
BEFORE INSERT OR UPDATE OF institution_id ON public.accounts
FOR EACH ROW
EXECUTE FUNCTION public.assign_default_account_institution();
