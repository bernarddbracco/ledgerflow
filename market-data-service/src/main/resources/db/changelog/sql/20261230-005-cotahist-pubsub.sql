ALTER TABLE market_data_import_runs
    ADD COLUMN storage_bucket VARCHAR(100),
    ADD COLUMN storage_object_name VARCHAR(500),
    ADD COLUMN storage_generation BIGINT,
    ADD COLUMN storage_crc32c VARCHAR(100),
    ADD COLUMN file_name VARCHAR(255),
    ADD COLUMN file_content_type VARCHAR(100),
    ADD COLUMN file_size_bytes BIGINT,
    ADD COLUMN processing_lease_until TIMESTAMPTZ;

ALTER TABLE market_data_import_runs
    DROP CONSTRAINT ck_market_data_import_status;

ALTER TABLE market_data_import_runs
    ADD CONSTRAINT ck_market_data_import_status
    CHECK (status IN ('UPLOADING', 'QUEUED', 'RUNNING', 'SUCCEEDED', 'PARTIAL', 'FAILED', 'CANCELLED'));

CREATE INDEX ix_market_data_import_runs_storage_object
    ON market_data_import_runs (storage_bucket, storage_object_name)
    WHERE storage_object_name IS NOT NULL;
