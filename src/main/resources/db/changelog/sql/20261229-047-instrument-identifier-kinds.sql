ALTER TABLE public.instrument_identifiers
    DROP CONSTRAINT IF EXISTS instrument_identifiers_kind_check;

ALTER TABLE public.instrument_identifiers
    ADD CONSTRAINT ck_instrument_identifiers_kind
    CHECK (kind IN ('CODE', 'ISIN', 'SELIC_CODE', 'MARKET_DATA'));
