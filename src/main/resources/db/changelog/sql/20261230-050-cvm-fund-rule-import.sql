-- Preserve the source identity of imported CVM rules and allow unknown validity dates.
ALTER TABLE fund_rules
    ALTER COLUMN effective_from DROP NOT NULL;

ALTER TABLE fund_rules
    DROP CONSTRAINT IF EXISTS ck_fund_rules_source_type;

ALTER TABLE fund_rules
    ADD CONSTRAINT ck_fund_rules_source_type
    CHECK (source_type IN ('CVM_REGULATION', 'CVM_PROSPECTUS', 'CVM_FORM', 'CVM_LAMINA', 'MANUAL', 'OTHER'));

CREATE INDEX IF NOT EXISTS ix_fund_rules_source_document
    ON fund_rules (instrument_id, rule_code, source_document_url);

CREATE UNIQUE INDEX IF NOT EXISTS uq_fund_rules_source_version
    ON fund_rules (instrument_id, rule_code, source_document_url, source_document_sha256)
    WHERE source_type = 'CVM_LAMINA'
      AND source_document_url IS NOT NULL AND source_document_sha256 IS NOT NULL;
