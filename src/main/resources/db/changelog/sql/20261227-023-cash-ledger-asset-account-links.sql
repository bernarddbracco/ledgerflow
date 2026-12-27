ALTER TABLE public.portfolio_cash_ledger_entries
    ADD COLUMN instrument_id UUID,
    ADD COLUMN source_account_id UUID,
    ADD COLUMN destination_account_id UUID;

ALTER TABLE public.portfolio_cash_ledger_entries
    ADD CONSTRAINT fk_cash_ledger_instrument
        FOREIGN KEY (instrument_id) REFERENCES public.investment_instruments(id) ON DELETE RESTRICT,
    ADD CONSTRAINT fk_cash_ledger_source_account
        FOREIGN KEY (source_account_id) REFERENCES public.accounts(id) ON DELETE RESTRICT,
    ADD CONSTRAINT fk_cash_ledger_destination_account
        FOREIGN KEY (destination_account_id) REFERENCES public.accounts(id) ON DELETE RESTRICT,
    ADD CONSTRAINT ck_cash_ledger_distinct_accounts
        CHECK (source_account_id IS NULL OR destination_account_id IS NULL
               OR source_account_id <> destination_account_id);

CREATE INDEX idx_cash_ledger_instrument
    ON public.portfolio_cash_ledger_entries (portfolio_id, instrument_id)
    WHERE instrument_id IS NOT NULL;

CREATE INDEX idx_cash_ledger_source_account
    ON public.portfolio_cash_ledger_entries (source_account_id)
    WHERE source_account_id IS NOT NULL;

CREATE INDEX idx_cash_ledger_destination_account
    ON public.portfolio_cash_ledger_entries (destination_account_id)
    WHERE destination_account_id IS NOT NULL;
