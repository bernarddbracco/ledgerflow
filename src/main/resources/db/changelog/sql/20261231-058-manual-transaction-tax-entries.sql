CREATE TABLE investment_transaction_tax_entries (
    id UUID PRIMARY KEY,
    investment_transaction_id UUID NOT NULL REFERENCES investment_transactions(id),
    owner_id UUID NOT NULL REFERENCES app_users(id),
    version_number INTEGER NOT NULL CHECK (version_number > 0),
    manual_income_tax_amount NUMERIC(24, 8),
    manual_iof_amount NUMERIC(24, 8),
    reason VARCHAR(1000),
    evidence_reference VARCHAR(1500),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT ck_transaction_tax_nonnegative CHECK (
        (manual_income_tax_amount IS NULL OR manual_income_tax_amount >= 0)
        AND (manual_iof_amount IS NULL OR manual_iof_amount >= 0)
    ),
    CONSTRAINT uk_transaction_tax_entry_version UNIQUE (investment_transaction_id, version_number)
);
CREATE INDEX idx_transaction_tax_entries_owner_transaction
    ON investment_transaction_tax_entries(owner_id, investment_transaction_id, version_number DESC);
CREATE TRIGGER trg_transaction_tax_entries_immutable
    BEFORE UPDATE OR DELETE ON investment_transaction_tax_entries
    FOR EACH ROW EXECUTE FUNCTION prevent_fund_tax_record_mutation();
