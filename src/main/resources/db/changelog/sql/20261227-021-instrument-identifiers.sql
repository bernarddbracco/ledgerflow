CREATE TABLE public.instrument_identifiers (
    id uuid PRIMARY KEY,
    instrument_id uuid NOT NULL REFERENCES public.investment_instruments(id) ON DELETE RESTRICT,
    kind varchar(12) NOT NULL CHECK (kind IN ('CODE', 'ISIN')),
    normalized_value varchar(40) NOT NULL CHECK (length(trim(normalized_value)) > 0),
    CONSTRAINT uk_instrument_identifier UNIQUE (kind, normalized_value)
);

CREATE INDEX idx_instrument_identifiers_instrument ON public.instrument_identifiers(instrument_id);
CREATE UNIQUE INDEX uk_instrument_one_isin ON public.instrument_identifiers(instrument_id) WHERE kind = 'ISIN';

INSERT INTO public.instrument_identifiers (id, instrument_id, kind, normalized_value)
SELECT gen_random_uuid(), id, 'CODE', lower(trim(normalized_code))
FROM public.investment_instruments;

INSERT INTO public.instrument_identifiers (id, instrument_id, kind, normalized_value)
SELECT gen_random_uuid(), id, 'ISIN', upper(trim(isin))
FROM public.investment_instruments WHERE isin IS NOT NULL AND trim(isin) <> '';
