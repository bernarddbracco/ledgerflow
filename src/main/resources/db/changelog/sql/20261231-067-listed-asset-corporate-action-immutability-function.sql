CREATE OR REPLACE FUNCTION public.prevent_listed_asset_corporate_action_mutation()
RETURNS trigger
LANGUAGE plpgsql
AS $$
BEGIN
    RAISE EXCEPTION 'listed asset corporate action source and audit records are append-only';
END;
$$;
