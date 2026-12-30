ALTER TABLE public.investment_instruments
    ADD COLUMN issuer_id UUID;

ALTER TABLE public.investment_instruments
    ADD CONSTRAINT fk_investment_instruments_issuer
    FOREIGN KEY (issuer_id) REFERENCES public.issuers(id) ON DELETE RESTRICT;

CREATE INDEX idx_investment_instruments_issuer_id
    ON public.investment_instruments(issuer_id);

UPDATE public.investment_instruments
SET issuer_id = (SELECT id FROM public.issuers WHERE code = 'TESOURO_DIRETO')
WHERE lower(trim(coalesce(issuer, ''))) IN ('tesouro direto', 'tesouro nacional');
