ALTER TABLE market_data_import_runs ADD COLUMN last_heartbeat_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP;
UPDATE market_data_import_runs SET last_heartbeat_at = started_at WHERE status = 'RUNNING';
