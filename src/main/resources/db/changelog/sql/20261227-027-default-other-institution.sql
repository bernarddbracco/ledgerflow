-- Ensure every environment has the fallback institution, without duplicating an existing catalog row.
INSERT INTO public.financial_institutions
    (catalog_key, compe_code, ispb, short_name, name, participates_compe, catalog_source, active, created_at)
VALUES
    ('OTHER', NULL, NULL, 'Outra instituição', 'Outra instituição (cadastro não listado)', FALSE, 'INTERNAL', TRUE, NOW())
ON CONFLICT (catalog_key) DO NOTHING;
