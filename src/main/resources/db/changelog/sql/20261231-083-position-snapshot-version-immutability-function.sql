CREATE OR REPLACE FUNCTION public.prevent_portfolio_position_snapshot_version_mutation()
RETURNS trigger
LANGUAGE plpgsql
AS $$
BEGIN
    RAISE EXCEPTION 'portfolio_position_snapshot_versions is append-only';
END;
$$;
