-- Existing portfolios without an investor remain readable.
-- NOT VALID skips the historical scan but enforces the rule for new/changed rows.
ALTER TABLE portfolios
    ADD CONSTRAINT ck_portfolios_investor_required
    CHECK (investor_id IS NOT NULL) NOT VALID;

COMMENT ON CONSTRAINT ck_portfolios_investor_required ON portfolios IS
    'New portfolio records and updates must reference an investor; historical rows are preserved until explicitly migrated.';
