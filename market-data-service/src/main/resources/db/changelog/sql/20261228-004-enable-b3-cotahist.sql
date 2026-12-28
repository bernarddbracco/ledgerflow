UPDATE market_data_providers
SET enabled = TRUE,
    updated_at = CURRENT_TIMESTAMP
WHERE code = 'B3_COTAHIST';

-- ANBIMA remains disabled and reserved for a future production/client rollout.
