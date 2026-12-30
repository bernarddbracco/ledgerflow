CREATE TABLE public.smart_import_jobs (
    id uuid PRIMARY KEY,
    owner_id uuid NOT NULL REFERENCES public.app_users(id) ON DELETE RESTRICT,
    portfolio_id uuid NOT NULL REFERENCES public.portfolios(id) ON DELETE RESTRICT,
    original_filename varchar(255) NOT NULL,
    source_file_sha256 varchar(64) NOT NULL,
    extraction_id uuid NOT NULL,
    model varchar(100) NOT NULL,
    document_type varchar(40) NOT NULL,
    status varchar(24) NOT NULL
        CHECK (status IN ('ANALYZED', 'REVIEWED', 'CONFIRMED', 'FAILED', 'EXPIRED')),
    position_count integer NOT NULL DEFAULT 0 CHECK (position_count >= 0),
    transaction_count integer NOT NULL DEFAULT 0 CHECK (transaction_count >= 0),
    cash_movement_count integer NOT NULL DEFAULT 0 CHECK (cash_movement_count >= 0),
    extraction_payload jsonb NOT NULL,
    created_at timestamptz(6) NOT NULL,
    updated_at timestamptz(6) NOT NULL
);

CREATE INDEX idx_smart_import_jobs_owner_portfolio_created
    ON public.smart_import_jobs(owner_id, portfolio_id, created_at DESC);

CREATE INDEX idx_smart_import_jobs_source_hash
    ON public.smart_import_jobs(owner_id, source_file_sha256);
