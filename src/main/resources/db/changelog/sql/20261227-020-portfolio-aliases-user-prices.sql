CREATE TABLE public.portfolio_instrument_aliases (
    id uuid PRIMARY KEY,
    portfolio_id uuid NOT NULL REFERENCES public.portfolios(id) ON DELETE RESTRICT,
    instrument_id uuid NOT NULL REFERENCES public.investment_instruments(id) ON DELETE RESTRICT,
    alias varchar(150) NOT NULL CHECK (length(trim(alias)) > 0),
    created_at timestamptz NOT NULL,
    updated_at timestamptz NOT NULL,
    CONSTRAINT uk_portfolio_instrument_alias UNIQUE (portfolio_id, instrument_id)
);

CREATE INDEX idx_portfolio_alias_instrument ON public.portfolio_instrument_aliases(instrument_id);

CREATE TABLE public.user_instrument_prices (
    id uuid PRIMARY KEY,
    user_id uuid NOT NULL REFERENCES public.app_users(id) ON DELETE RESTRICT,
    instrument_id uuid NOT NULL REFERENCES public.investment_instruments(id) ON DELETE RESTRICT,
    price numeric(24, 8) NOT NULL CHECK (price > 0),
    currency varchar(3) NOT NULL CHECK (currency ~ '^[A-Z]{3}$'),
    price_type varchar(24) NOT NULL,
    reference_date date NOT NULL,
    recorded_at timestamptz NOT NULL,
    origin varchar(40) NOT NULL CHECK (length(trim(origin)) > 0),
    reason varchar(500) NOT NULL CHECK (length(trim(reason)) > 0),
    superseded_at timestamptz NULL
);

CREATE UNIQUE INDEX uk_user_instrument_price_active
    ON public.user_instrument_prices(user_id, instrument_id, currency, price_type, reference_date)
    WHERE superseded_at IS NULL;
CREATE INDEX idx_user_instrument_price_history
    ON public.user_instrument_prices(user_id, instrument_id, reference_date DESC);
