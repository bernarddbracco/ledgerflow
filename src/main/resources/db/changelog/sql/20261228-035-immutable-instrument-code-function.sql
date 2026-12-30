CREATE FUNCTION public.prevent_instrument_code_change() RETURNS trigger
LANGUAGE plpgsql AS $$
BEGIN
    IF NEW.code IS DISTINCT FROM OLD.code OR NEW.normalized_code IS DISTINCT FROM OLD.normalized_code THEN
        RAISE EXCEPTION 'Instrument code cannot be changed after creation' USING ERRCODE = '23514';
    END IF;
    RETURN NEW;
END;
$$;
