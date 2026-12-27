CREATE TABLE public.securities_lending_contracts (
    id UUID PRIMARY KEY,
    owner_id UUID NOT NULL,
    portfolio_id UUID NOT NULL,
    instrument_id UUID NOT NULL,
    account_id UUID NOT NULL,
    direction VARCHAR(10) NOT NULL,
    quantity NUMERIC(24, 8) NOT NULL,
    annual_fee_rate NUMERIC(16, 8) NOT NULL,
    collateral_percent NUMERIC(16, 8),
    start_date DATE NOT NULL,
    end_date DATE,
    counterparty VARCHAR(150),
    contract_reference VARCHAR(100),
    notes VARCHAR(500),
    status VARCHAR(12) NOT NULL DEFAULT 'OPEN',
    close_reason VARCHAR(500),
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    closed_at TIMESTAMPTZ,
    CONSTRAINT fk_securities_lending_owner FOREIGN KEY (owner_id) REFERENCES public.app_users(id) ON DELETE RESTRICT,
    CONSTRAINT fk_securities_lending_portfolio FOREIGN KEY (portfolio_id) REFERENCES public.portfolios(id) ON DELETE RESTRICT,
    CONSTRAINT fk_securities_lending_instrument FOREIGN KEY (instrument_id) REFERENCES public.investment_instruments(id) ON DELETE RESTRICT,
    CONSTRAINT fk_securities_lending_account FOREIGN KEY (account_id) REFERENCES public.accounts(id) ON DELETE RESTRICT,
    CONSTRAINT ck_securities_lending_direction CHECK (direction IN ('LEND', 'BORROW')),
    CONSTRAINT ck_securities_lending_status CHECK (status IN ('OPEN', 'CLOSED', 'CANCELLED')),
    CONSTRAINT ck_securities_lending_quantity CHECK (quantity > 0),
    CONSTRAINT ck_securities_lending_fee_rate CHECK (annual_fee_rate > 0),
    CONSTRAINT ck_securities_lending_collateral CHECK (collateral_percent IS NULL OR collateral_percent >= 0),
    CONSTRAINT ck_securities_lending_dates CHECK (end_date IS NULL OR end_date >= start_date)
);

CREATE INDEX idx_securities_lending_owner_portfolio
    ON public.securities_lending_contracts (owner_id, portfolio_id, start_date DESC);
CREATE INDEX idx_securities_lending_instrument_status
    ON public.securities_lending_contracts (instrument_id, status);
