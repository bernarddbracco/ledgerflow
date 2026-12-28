INSERT INTO market_data_providers (code, display_name, base_url, access_model, enabled)
VALUES
    ('CVM', 'Comissão de Valores Mobiliários', 'https://dados.cvm.gov.br', 'PUBLIC_DATASET', FALSE),
    ('TESOURO_DIRETO', 'Tesouro Direto / Tesouro Transparente', 'https://www.tesourotransparente.gov.br', 'PUBLIC_DATASET', FALSE),
    ('BCB_SGS', 'Banco Central do Brasil - SGS', 'https://www3.bcb.gov.br/sgspub/rest/odata', 'PUBLIC_ODATA', FALSE),
    ('B3_COTAHIST', 'B3 - COTAHIST', 'https://www.b3.com.br', 'LICENSE_OR_AUTHORIZED_FILE', FALSE),
    ('ANBIMA', 'ANBIMA', 'https://developers.anbima.com.br', 'CONTRACT_AND_CREDENTIALS', FALSE),
    ('BLS_CPI', 'U.S. Bureau of Labor Statistics - CPI', 'https://api.bls.gov/publicAPI/v2', 'PUBLIC_API_KEY_OPTIONAL', FALSE)
ON CONFLICT (code) DO NOTHING;
