ALTER TABLE public.investment_transactions
    ADD COLUMN account_id UUID;

ALTER TABLE public.investment_transactions
    ADD CONSTRAINT fk_investment_transactions_account
        FOREIGN KEY (account_id) REFERENCES public.accounts(id) ON DELETE RESTRICT;

CREATE INDEX idx_investment_transactions_account_id
    ON public.investment_transactions (account_id)
    WHERE account_id IS NOT NULL;
