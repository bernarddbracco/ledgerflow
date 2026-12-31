-- Tax rules are append-only versions; a new version supersedes a prior validity interval.
CREATE TABLE fund_tax_rules (
    id UUID PRIMARY KEY,
    instrument_id UUID NOT NULL REFERENCES investment_instruments(id),
    version_number INTEGER NOT NULL,
    effective_from DATE NOT NULL,
    effective_to DATE,
    come_cotas_enabled BOOLEAN NOT NULL DEFAULT FALSE,
    come_cotas_rate NUMERIC(9, 6),
    come_cotas_months INTEGER[] NOT NULL DEFAULT ARRAY[5, 11],
    income_tax_rate NUMERIC(9, 6),
    tax_regime VARCHAR(40) NOT NULL DEFAULT 'REGRESSIVE',
    source_type VARCHAR(30) NOT NULL DEFAULT 'MANUAL',
    source_reference VARCHAR(1500),
    evidence_text VARCHAR(4000),
    review_status VARCHAR(20) NOT NULL DEFAULT 'PENDING_REVIEW',
    created_by UUID NOT NULL REFERENCES app_users(id),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT ck_fund_tax_rule_dates CHECK (effective_to IS NULL OR effective_to >= effective_from),
    CONSTRAINT ck_fund_tax_rule_rates CHECK ((come_cotas_rate IS NULL OR come_cotas_rate BETWEEN 0 AND 1)
        AND (income_tax_rate IS NULL OR income_tax_rate BETWEEN 0 AND 1)),
    CONSTRAINT ck_fund_tax_rule_months CHECK (cardinality(come_cotas_months) <= 12
        AND come_cotas_months <@ ARRAY[1,2,3,4,5,6,7,8,9,10,11,12]),
    CONSTRAINT ck_fund_tax_rule_regime CHECK (tax_regime IN ('REGRESSIVE', 'FIXED', 'EXEMPT', 'CUSTOM')),
    CONSTRAINT ck_fund_tax_rule_source CHECK (source_type IN ('MANUAL', 'CVM_REGULATION', 'PROSPECTUS', 'OTHER')),
    CONSTRAINT ck_fund_tax_rule_review CHECK (review_status IN ('PENDING_REVIEW', 'CONFIRMED', 'REJECTED')),
    CONSTRAINT uq_fund_tax_rule_version UNIQUE (instrument_id, version_number)
);
CREATE INDEX ix_fund_tax_rules_effective ON fund_tax_rules (instrument_id, effective_from DESC, effective_to);

CREATE TABLE fund_tax_events (
    id UUID PRIMARY KEY,
    owner_id UUID NOT NULL REFERENCES app_users(id),
    event_date DATE NOT NULL,
    event_type VARCHAR(30) NOT NULL DEFAULT 'SPECIAL_COME_COTAS',
    description VARCHAR(500) NOT NULL,
    justification VARCHAR(2000) NOT NULL,
    evidence_reference VARCHAR(1500),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT ck_fund_tax_event_type CHECK (event_type IN ('SPECIAL_COME_COTAS', 'TAX_ADJUSTMENT'))
);
CREATE INDEX ix_fund_tax_events_owner_date ON fund_tax_events (owner_id, event_date DESC);

CREATE TABLE fund_tax_event_instruments (
    event_id UUID NOT NULL REFERENCES fund_tax_events(id),
    instrument_id UUID NOT NULL REFERENCES investment_instruments(id),
    PRIMARY KEY (event_id, instrument_id)
);

CREATE TABLE investment_lot_tax_snapshots (
    id UUID PRIMARY KEY,
    owner_id UUID NOT NULL REFERENCES app_users(id),
    portfolio_id UUID NOT NULL REFERENCES portfolios(id),
    instrument_id UUID NOT NULL REFERENCES investment_instruments(id),
    investment_lot_id UUID NOT NULL REFERENCES investment_lots(id),
    snapshot_date DATE NOT NULL,
    lot_quantity NUMERIC(24, 8) NOT NULL,
    unit_price NUMERIC(24, 8) NOT NULL,
    gross_market_value NUMERIC(24, 8) NOT NULL,
    acquisition_cost_basis NUMERIC(24, 8) NOT NULL,
    taxable_gain_basis NUMERIC(24, 8) NOT NULL,
    income_tax_rate NUMERIC(9, 6),
    come_cotas_rate NUMERIC(9, 6),
    come_cotas_advance NUMERIC(24, 8) NOT NULL DEFAULT 0,
    tax_rule_id UUID REFERENCES fund_tax_rules(id),
    provenance VARCHAR(40) NOT NULL,
    calculation_memory JSONB NOT NULL DEFAULT '{}'::jsonb,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT ck_lot_tax_snapshot_positive CHECK (lot_quantity > 0 AND unit_price >= 0),
    CONSTRAINT ck_lot_tax_snapshot_provenance CHECK (provenance IN ('CALCULATED', 'MANUAL_BASELINE', 'RECONSTRUCTED'))
);
CREATE INDEX ix_lot_tax_snapshots_owner_portfolio_date ON investment_lot_tax_snapshots (owner_id, portfolio_id, snapshot_date DESC);
CREATE INDEX ix_lot_tax_snapshots_lot_date ON investment_lot_tax_snapshots (investment_lot_id, snapshot_date DESC);

CREATE TABLE fund_tax_event_lots (
    event_id UUID NOT NULL REFERENCES fund_tax_events(id),
    snapshot_id UUID NOT NULL REFERENCES investment_lot_tax_snapshots(id),
    PRIMARY KEY (event_id, snapshot_id)
);

CREATE TABLE investment_lot_tax_adjustments (
    id UUID PRIMARY KEY,
    owner_id UUID NOT NULL REFERENCES app_users(id),
    investment_lot_id UUID NOT NULL REFERENCES investment_lots(id),
    adjustment_date DATE NOT NULL,
    adjustment_type VARCHAR(30) NOT NULL,
    amount NUMERIC(24, 8) NOT NULL,
    reason VARCHAR(1000) NOT NULL,
    evidence_reference VARCHAR(1500),
    created_by UUID NOT NULL REFERENCES app_users(id),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT ck_lot_tax_adjustment_type CHECK (adjustment_type IN ('COME_COTAS_CREDIT', 'COST_BASIS', 'TAX_BASE', 'OTHER'))
);
CREATE INDEX ix_lot_tax_adjustments_owner_lot ON investment_lot_tax_adjustments (owner_id, investment_lot_id, adjustment_date DESC);

CREATE TABLE fund_redemption_tax_previews (
    id UUID PRIMARY KEY,
    owner_id UUID NOT NULL REFERENCES app_users(id),
    portfolio_id UUID NOT NULL REFERENCES portfolios(id),
    instrument_id UUID NOT NULL REFERENCES investment_instruments(id),
    preview_date DATE NOT NULL,
    requested_quantity NUMERIC(24, 8) NOT NULL,
    unit_price NUMERIC(24, 8) NOT NULL,
    allocation_strategy VARCHAR(20) NOT NULL,
    gross_amount NUMERIC(24, 8) NOT NULL,
    allocated_cost_basis NUMERIC(24, 8) NOT NULL,
    taxable_gain NUMERIC(24, 8) NOT NULL,
    estimated_income_tax NUMERIC(24, 8) NOT NULL,
    come_cotas_credit NUMERIC(24, 8) NOT NULL DEFAULT 0,
    estimated_tax_due NUMERIC(24, 8) NOT NULL,
    tax_rule_id UUID REFERENCES fund_tax_rules(id),
    allocation_details JSONB NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT ck_fund_redemption_preview_strategy CHECK (allocation_strategy IN ('FIFO', 'LIFO', 'LOWEST_TAX', 'MANUAL')),
    CONSTRAINT ck_fund_redemption_preview_quantity CHECK (requested_quantity > 0)
);
CREATE INDEX ix_fund_redemption_previews_owner_date ON fund_redemption_tax_previews (owner_id, created_at DESC);

CREATE TABLE fund_tax_audit_history (
    id UUID PRIMARY KEY,
    owner_id UUID NOT NULL REFERENCES app_users(id),
    aggregate_type VARCHAR(40) NOT NULL,
    aggregate_id UUID NOT NULL,
    action VARCHAR(40) NOT NULL,
    actor_id UUID NOT NULL REFERENCES app_users(id),
    reason VARCHAR(1000),
    before_state JSONB,
    after_state JSONB,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE INDEX ix_fund_tax_audit_owner_created ON fund_tax_audit_history (owner_id, created_at DESC);

CREATE OR REPLACE FUNCTION prevent_fund_tax_record_mutation()
RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION 'Fund tax records are append-only; create a new version or compensating record';
END;
$$;
CREATE TRIGGER trg_fund_tax_rules_immutable BEFORE UPDATE OR DELETE ON fund_tax_rules
    FOR EACH ROW EXECUTE FUNCTION prevent_fund_tax_record_mutation();
CREATE TRIGGER trg_fund_tax_events_immutable BEFORE UPDATE OR DELETE ON fund_tax_events
    FOR EACH ROW EXECUTE FUNCTION prevent_fund_tax_record_mutation();
CREATE TRIGGER trg_fund_tax_snapshots_immutable BEFORE UPDATE OR DELETE ON investment_lot_tax_snapshots
    FOR EACH ROW EXECUTE FUNCTION prevent_fund_tax_record_mutation();
CREATE TRIGGER trg_fund_tax_adjustments_immutable BEFORE UPDATE OR DELETE ON investment_lot_tax_adjustments
    FOR EACH ROW EXECUTE FUNCTION prevent_fund_tax_record_mutation();
CREATE TRIGGER trg_fund_tax_previews_immutable BEFORE UPDATE OR DELETE ON fund_redemption_tax_previews
    FOR EACH ROW EXECUTE FUNCTION prevent_fund_tax_record_mutation();
CREATE TRIGGER trg_fund_tax_audit_immutable BEFORE UPDATE OR DELETE ON fund_tax_audit_history
    FOR EACH ROW EXECUTE FUNCTION prevent_fund_tax_record_mutation();
