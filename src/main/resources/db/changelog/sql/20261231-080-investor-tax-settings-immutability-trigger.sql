CREATE TRIGGER trg_investor_tax_settings_immutable
    BEFORE UPDATE OR DELETE ON public.investor_tax_settings
    FOR EACH ROW EXECUTE FUNCTION public.prevent_investor_tax_settings_mutation();

CREATE TRIGGER trg_investor_tax_settings_no_truncate
    BEFORE TRUNCATE ON public.investor_tax_settings
    FOR EACH STATEMENT EXECUTE FUNCTION public.prevent_investor_tax_settings_mutation();

