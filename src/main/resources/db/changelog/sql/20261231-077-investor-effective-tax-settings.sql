-- Effective-dated investor-level IR and IOF collection settings.
CREATE TABLE public.investor_tax_settings (
    id uuid PRIMARY KEY,
    owner_id uuid NOT NULL REFERENCES public.app_users(id),
    investor_id uuid NOT NULL REFERENCES public.investors(id),
    income_tax_enabled boolean NOT NULL DEFAULT true,
    iof_enabled boolean NOT NULL DEFAULT true,
    effective_from date NOT NULL,
    effective_to date,
    reason varchar(500),
    evidence_reference varchar(1000),
    created_at timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT ck_investor_tax_settings_dates CHECK (effective_to IS NULL OR effective_to >= effective_from)
);
CREATE INDEX idx_investor_tax_settings_effective
    ON public.investor_tax_settings (owner_id, investor_id, effective_from DESC, created_at DESC, effective_to);
CREATE INDEX idx_investor_tax_settings_owner
    ON public.investor_tax_settings (owner_id, investor_id);


