UPDATE market_data_providers
SET enabled = TRUE,
    access_model = 'LICENSE_OR_AUTHORIZED_FILE',
    updated_at = CURRENT_TIMESTAMP
WHERE code = 'B3_COTAHIST';

-- ANBIMA remains disabled and is deferred to a future production/client rollout.
