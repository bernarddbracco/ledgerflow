CREATE OR REPLACE FUNCTION prevent_fund_tax_record_mutation()
RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION 'Fund tax records are append-only; create a new version or compensating record';
END;
$$;
