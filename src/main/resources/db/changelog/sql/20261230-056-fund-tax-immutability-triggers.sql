CREATE TRIGGER trg_fund_tax_rules_immutable BEFORE UPDATE OR DELETE ON fund_tax_rules
    FOR EACH ROW EXECUTE FUNCTION prevent_fund_tax_record_mutation();
CREATE TRIGGER trg_fund_tax_events_immutable BEFORE UPDATE OR DELETE ON fund_tax_events
    FOR EACH ROW EXECUTE FUNCTION prevent_fund_tax_record_mutation();
CREATE TRIGGER trg_fund_tax_event_instruments_immutable BEFORE UPDATE OR DELETE ON fund_tax_event_instruments
    FOR EACH ROW EXECUTE FUNCTION prevent_fund_tax_record_mutation();
CREATE TRIGGER trg_fund_tax_event_lots_immutable BEFORE UPDATE OR DELETE ON fund_tax_event_lots
    FOR EACH ROW EXECUTE FUNCTION prevent_fund_tax_record_mutation();
CREATE TRIGGER trg_fund_tax_snapshots_immutable BEFORE UPDATE OR DELETE ON investment_lot_tax_snapshots
    FOR EACH ROW EXECUTE FUNCTION prevent_fund_tax_record_mutation();
CREATE TRIGGER trg_fund_tax_adjustments_immutable BEFORE UPDATE OR DELETE ON investment_lot_tax_adjustments
    FOR EACH ROW EXECUTE FUNCTION prevent_fund_tax_record_mutation();
CREATE TRIGGER trg_fund_tax_previews_immutable BEFORE UPDATE OR DELETE ON fund_redemption_tax_previews
    FOR EACH ROW EXECUTE FUNCTION prevent_fund_tax_record_mutation();
CREATE TRIGGER trg_fund_tax_preview_allocations_immutable BEFORE UPDATE OR DELETE ON fund_redemption_tax_preview_allocations
    FOR EACH ROW EXECUTE FUNCTION prevent_fund_tax_record_mutation();
CREATE TRIGGER trg_fund_tax_executions_immutable BEFORE UPDATE OR DELETE ON fund_redemption_tax_executions
    FOR EACH ROW EXECUTE FUNCTION prevent_fund_tax_record_mutation();
CREATE TRIGGER trg_fund_tax_audit_immutable BEFORE UPDATE OR DELETE ON fund_tax_audit_history
    FOR EACH ROW EXECUTE FUNCTION prevent_fund_tax_record_mutation();
