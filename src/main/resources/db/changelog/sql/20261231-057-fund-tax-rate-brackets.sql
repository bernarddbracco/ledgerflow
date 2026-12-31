-- Versioned progressive income-tax brackets by fund classification and calendar holding period.
CREATE TABLE fund_tax_rate_brackets (
    id UUID PRIMARY KEY,
    tax_regime VARCHAR(20) NOT NULL,
    min_holding_days INTEGER NOT NULL,
    max_holding_days INTEGER,
    income_tax_rate NUMERIC(9, 6) NOT NULL,
    effective_from DATE NOT NULL,
    effective_to DATE,
    source_reference VARCHAR(1500) NOT NULL,
    review_status VARCHAR(20) NOT NULL DEFAULT 'CONFIRMED',
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT ck_fund_tax_bracket_regime CHECK (tax_regime IN ('SHORT_TERM', 'LONG_TERM')),
    CONSTRAINT ck_fund_tax_bracket_days CHECK (min_holding_days >= 0 AND (max_holding_days IS NULL OR max_holding_days >= min_holding_days)),
    CONSTRAINT ck_fund_tax_bracket_rate CHECK (income_tax_rate BETWEEN 0 AND 1),
    CONSTRAINT ck_fund_tax_bracket_dates CHECK (effective_to IS NULL OR effective_to >= effective_from),
    CONSTRAINT ck_fund_tax_bracket_review CHECK (review_status IN ('PENDING_REVIEW', 'CONFIRMED', 'REJECTED')),
    CONSTRAINT uq_fund_tax_bracket_version UNIQUE (tax_regime, min_holding_days, effective_from)
);
CREATE INDEX ix_fund_tax_brackets_lookup
    ON fund_tax_rate_brackets (tax_regime, min_holding_days, effective_from DESC, effective_to);

INSERT INTO fund_tax_rate_brackets
(id, tax_regime, min_holding_days, max_holding_days, income_tax_rate, effective_from, source_reference, review_status)
VALUES
(gen_random_uuid(), 'SHORT_TERM', 0, 180, 0.225, DATE '2024-01-01', 'User-provided schedule; validate against current fund rules', 'CONFIRMED'),
(gen_random_uuid(), 'SHORT_TERM', 181, NULL, 0.20, DATE '2024-01-01', 'User-provided schedule; validate against current fund rules', 'CONFIRMED'),
(gen_random_uuid(), 'LONG_TERM', 0, 180, 0.225, DATE '2024-01-01', 'User-provided schedule; validate against current fund rules', 'CONFIRMED'),
(gen_random_uuid(), 'LONG_TERM', 181, 360, 0.20, DATE '2024-01-01', 'User-provided schedule; validate against current fund rules', 'CONFIRMED'),
(gen_random_uuid(), 'LONG_TERM', 361, 720, 0.175, DATE '2024-01-01', 'User-provided schedule; validate against current fund rules', 'CONFIRMED'),
(gen_random_uuid(), 'LONG_TERM', 721, NULL, 0.15, DATE '2024-01-01', 'User-provided schedule; validate against current fund rules', 'CONFIRMED');

ALTER TABLE fund_tax_rules DROP CONSTRAINT ck_fund_tax_rule_regime;
ALTER TABLE fund_tax_rules ADD CONSTRAINT ck_fund_tax_rule_regime
    CHECK (tax_regime IN ('REGRESSIVE', 'SHORT_TERM', 'LONG_TERM', 'FIXED', 'EXEMPT', 'CUSTOM'));
