ALTER TABLE public.portfolio_position_snapshots
    DROP CONSTRAINT IF EXISTS ck_portfolio_position_snapshot_quality;

ALTER TABLE public.portfolio_position_snapshots
    ADD CONSTRAINT ck_portfolio_position_snapshot_quality
    CHECK (quality_status IN ('COMPLETE', 'PARTIAL', 'PENDING', 'FAILED', 'STALE', 'CARRIED_FORWARD'));

ALTER TABLE public.portfolio_position_snapshot_versions
    DROP CONSTRAINT IF EXISTS portfolio_position_snapshot_versions_quality_status_check;

ALTER TABLE public.portfolio_position_snapshot_versions
    ADD CONSTRAINT ck_portfolio_position_snapshot_version_quality
    CHECK (quality_status IN ('COMPLETE', 'PARTIAL', 'PENDING', 'FAILED', 'STALE', 'CARRIED_FORWARD'));
