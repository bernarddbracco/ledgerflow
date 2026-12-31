ALTER TABLE fund_tax_rules
    ADD COLUMN iof_enabled BOOLEAN NOT NULL DEFAULT FALSE;

ALTER TABLE fund_redemption_tax_previews
    ADD COLUMN estimated_iof NUMERIC(24, 8) NOT NULL DEFAULT 0;

ALTER TABLE investment_transaction_tax_entries
    ADD COLUMN calculated_income_tax_amount NUMERIC(24, 8),
    ADD COLUMN calculated_iof_amount NUMERIC(24, 8),
    ADD COLUMN calculation_details JSONB,
    ADD COLUMN income_tax_regime VARCHAR(30);

ALTER TABLE investment_transaction_tax_entries
    ADD CONSTRAINT ck_transaction_tax_calculated_nonnegative CHECK (
        (calculated_income_tax_amount IS NULL OR calculated_income_tax_amount >= 0)
        AND (calculated_iof_amount IS NULL OR calculated_iof_amount >= 0)
    );

ALTER TABLE investment_transaction_tax_entries
    ADD CONSTRAINT ck_transaction_tax_regime CHECK (
        income_tax_regime IS NULL OR income_tax_regime IN ('STANDARD_REGRESSIVE', 'EXEMPT')
    );

ALTER TABLE fund_redemption_tax_preview_allocations
    ADD COLUMN estimated_iof NUMERIC(24, 8) NOT NULL DEFAULT 0;
