CREATE TRIGGER immutable_instrument_code
BEFORE UPDATE OF code, normalized_code ON public.investment_instruments
FOR EACH ROW EXECUTE FUNCTION public.prevent_instrument_code_change();
