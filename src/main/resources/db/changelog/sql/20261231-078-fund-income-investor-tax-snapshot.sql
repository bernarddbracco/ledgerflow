-- Preserve the investor-level tax switches and exact effective-dated setting
-- used for each fund income allocation.
ALTER TABLE public.fund_income_event_portfolios
    ADD COLUMN investor_tax_settings_id uuid REFERENCES public.investor_tax_settings(id),
    ADD COLUMN investor_income_tax_enabled boolean NOT NULL DEFAULT true,
    ADD COLUMN investor_iof_enabled boolean NOT NULL DEFAULT true,
    ADD COLUMN investor_nationality_country_code varchar(2),
    ADD COLUMN investor_type varchar(20),
    ADD COLUMN investor_tax_residency_status varchar(20),
    ADD COLUMN investor_tax_residence_country_code varchar(2);
CREATE INDEX idx_fund_income_portfolio_tax_settings
    ON public.fund_income_event_portfolios (investor_tax_settings_id);

