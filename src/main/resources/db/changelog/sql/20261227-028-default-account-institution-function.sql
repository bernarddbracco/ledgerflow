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
