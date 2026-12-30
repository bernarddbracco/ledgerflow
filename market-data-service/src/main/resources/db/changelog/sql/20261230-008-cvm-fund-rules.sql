-- Deterministically extracted CVM fund rules, kept separate from Core-owned fund instruments.
CREATE TABLE cvm_fund_rules (
    id UUID PRIMARY KEY,
    cvm_entity_type VARCHAR(20) NOT NULL,
    cvm_entity_id VARCHAR(100),
    cnpj VARCHAR(14),
    rule_code VARCHAR(80) NOT NULL,
    value_numeric NUMERIC(24, 8),
    value_text VARCHAR(2000),
    unit VARCHAR(30) NOT NULL,
    effective_from DATE,
    effective_to DATE,
    source_document_id UUID REFERENCES cvm_fund_documents(id) ON DELETE SET NULL,
    source_page INTEGER,
    evidence_text VARCHAR(4000),
    extraction_method VARCHAR(30) NOT NULL,
    confidence NUMERIC(5, 4),
    review_status VARCHAR(30) NOT NULL DEFAULT 'PENDING_REVIEW',
    extracted_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT ck_cvm_fund_rules_entity CHECK (cvm_entity_type IN ('FUND', 'CLASS', 'SUBCLASS')),
    CONSTRAINT ck_cvm_fund_rules_cnpj CHECK (cnpj IS NULL OR cnpj ~ '^[0-9]{14}$'),
    CONSTRAINT ck_cvm_fund_rules_validity CHECK (effective_to IS NULL OR effective_from IS NULL OR effective_to >= effective_from),
    CONSTRAINT ck_cvm_fund_rules_value CHECK (value_numeric IS NOT NULL OR value_text IS NOT NULL),
    CONSTRAINT ck_cvm_fund_rules_unit CHECK (unit IN ('BUSINESS_DAYS', 'CALENDAR_DAYS', 'PERCENTAGE', 'CURRENCY', 'AMOUNT', 'TEXT', 'BOOLEAN', 'MONTHS')),
    CONSTRAINT ck_cvm_fund_rules_extraction CHECK (extraction_method IN ('JAVA_RULE', 'PDF_TEXT', 'OCR')),
    CONSTRAINT ck_cvm_fund_rules_confidence CHECK (confidence IS NULL OR (confidence >= 0 AND confidence <= 1)),
    CONSTRAINT ck_cvm_fund_rules_review CHECK (review_status IN ('PENDING_REVIEW', 'CONFIRMED', 'REJECTED')),
    CONSTRAINT ck_cvm_fund_rules_page CHECK (source_page IS NULL OR source_page > 0)
);

CREATE INDEX ix_cvm_fund_rules_entity ON cvm_fund_rules (cvm_entity_type, cvm_entity_id, rule_code);
CREATE INDEX ix_cvm_fund_rules_cnpj ON cvm_fund_rules (cnpj, rule_code);
CREATE INDEX ix_cvm_fund_rules_review ON cvm_fund_rules (review_status, extracted_at DESC);

CREATE UNIQUE INDEX uq_cvm_fund_rules_document_code
    ON cvm_fund_rules (source_document_id, rule_code)
    WHERE source_document_id IS NOT NULL;
