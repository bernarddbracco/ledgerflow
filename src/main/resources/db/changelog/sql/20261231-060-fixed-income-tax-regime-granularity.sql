ALTER TABLE investment_transaction_tax_entries
    DROP CONSTRAINT ck_transaction_tax_regime;

ALTER TABLE investment_transaction_tax_entries
    ADD CONSTRAINT ck_transaction_tax_regime CHECK (
        income_tax_regime IS NULL OR income_tax_regime IN (
            'STANDARD_REGRESSIVE', 'INCOME_TAX_EXEMPT', 'EXEMPT'
        )
    );
