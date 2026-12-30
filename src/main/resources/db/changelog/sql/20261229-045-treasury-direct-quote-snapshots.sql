CREATE TABLE public.treasury_direct_quotes (
    id UUID PRIMARY KEY,
    instrument_id UUID NOT NULL REFERENCES public.investment_instruments(id) ON DELETE RESTRICT,
    official_title VARCHAR(200) NOT NULL,
    reference_date DATE NOT NULL,
    purchase_rate NUMERIC(24, 10),
    redemption_rate NUMERIC(24, 10),
    purchase_price NUMERIC(24, 8),
    redemption_price NUMERIC(24, 8),
    mark_to_market_price NUMERIC(24, 8),
    source VARCHAR(60) NOT NULL DEFAULT 'TESOURO_TRANSPARENTE',
    imported_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT uk_treasury_direct_quote_instrument_date UNIQUE (instrument_id, reference_date)
);
CREATE INDEX idx_treasury_direct_quotes_reference_date
    ON public.treasury_direct_quotes (reference_date DESC);
