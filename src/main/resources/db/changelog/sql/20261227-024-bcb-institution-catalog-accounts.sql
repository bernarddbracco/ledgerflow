-- Source: Banco Central do Brasil, Relação de Participantes do STR (CSV).
-- https://www.bcb.gov.br/content/estabilidadefinanceira/str1/ParticipantesSTR.csv
-- Source snapshot date: 2026-12-18. Keep codes as strings to preserve leading zeros.
CREATE TABLE public.financial_institutions (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    catalog_key VARCHAR(40) NOT NULL,
    compe_code VARCHAR(3),
    ispb VARCHAR(8),
    short_name VARCHAR(100) NOT NULL,
    name VARCHAR(180) NOT NULL,
    participates_compe BOOLEAN NOT NULL DEFAULT FALSE,
    catalog_source VARCHAR(20) NOT NULL,
    source_updated_at DATE,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT uk_financial_institutions_catalog_key UNIQUE (catalog_key),
    CONSTRAINT uk_financial_institutions_compe_code UNIQUE (compe_code),
    CONSTRAINT uk_financial_institutions_ispb UNIQUE (ispb),
    CONSTRAINT ck_financial_institutions_compe_code
        CHECK (compe_code IS NULL OR char_length(compe_code) = 3),
    CONSTRAINT ck_financial_institutions_ispb
        CHECK (ispb IS NULL OR char_length(ispb) = 8),
    CONSTRAINT ck_financial_institutions_source
        CHECK (catalog_source IN ('BCB_STR', 'INTERNAL'))
);

INSERT INTO public.financial_institutions
    (catalog_key, compe_code, ispb, short_name, name, participates_compe, catalog_source, source_updated_at)
VALUES
    ('OTHER', NULL, NULL, 'Outra instituição', 'Outra instituição (cadastro não listado)', FALSE, 'INTERNAL', NULL),
    ('BCB-001', '001', '00000000', 'Banco do Brasil', 'Banco do Brasil S.A.', TRUE, 'BCB_STR', DATE '2026-12-18'),
    ('BCB-004', '004', '07237373', 'Banco do Nordeste', 'Banco do Nordeste do Brasil S.A.', TRUE, 'BCB_STR', DATE '2026-12-18'),
    ('BCB-007', '007', '33657248', 'BNDES', 'Banco Nacional de Desenvolvimento Econômico e Social', FALSE, 'BCB_STR', DATE '2026-12-18'),
    ('BCB-021', '021', '28127603', 'Banestes', 'Banco do Estado do Espírito Santo S.A.', TRUE, 'BCB_STR', DATE '2026-12-18'),
    ('BCB-033', '033', '90400888', 'Santander', 'Banco Santander (Brasil) S.A.', TRUE, 'BCB_STR', DATE '2026-12-18'),
    ('BCB-037', '037', '04913711', 'Banpará', 'Banco do Estado do Pará S.A.', TRUE, 'BCB_STR', DATE '2026-12-18'),
    ('BCB-041', '041', '92702067', 'Banrisul', 'Banco do Estado do Rio Grande do Sul S.A.', TRUE, 'BCB_STR', DATE '2026-12-18'),
    ('BCB-047', '047', '13009717', 'Banese', 'Banco do Estado de Sergipe S.A.', TRUE, 'BCB_STR', DATE '2026-12-18'),
    ('BCB-070', '070', '00000208', 'BRB', 'BRB - Banco de Brasília S.A.', TRUE, 'BCB_STR', DATE '2026-12-18'),
    ('BCB-077', '077', '00416968', 'Banco Inter', 'Banco Inter S.A.', TRUE, 'BCB_STR', DATE '2026-12-18'),
    ('BCB-104', '104', '00360305', 'Caixa Econômica Federal', 'Caixa Econômica Federal', TRUE, 'BCB_STR', DATE '2026-12-18'),
    ('BCB-237', '237', '60746948', 'Bradesco', 'Banco Bradesco S.A.', TRUE, 'BCB_STR', DATE '2026-12-18'),
    ('BCB-341', '341', '60701190', 'Itaú Unibanco', 'Itaú Unibanco S.A.', TRUE, 'BCB_STR', DATE '2026-12-18'),
    ('BCB-422', '422', '58160789', 'Banco Safra', 'Banco Safra S.A.', TRUE, 'BCB_STR', DATE '2026-12-18'),
    ('BCB-655', '655', '59588111', 'Banco BV', 'Banco BV S.A.', TRUE, 'BCB_STR', DATE '2026-12-18'),
    ('BCB-748', '748', '01181521', 'Sicredi', 'Banco Cooperativo Sicredi S.A.', TRUE, 'BCB_STR', DATE '2026-12-18'),
    ('BCB-756', '756', '02038232', 'Sicoob', 'Banco Cooperativo Sicoob S.A.', TRUE, 'BCB_STR', DATE '2026-12-18');

ALTER TABLE public.accounts
    ADD COLUMN institution_id UUID,
    ADD COLUMN currency VARCHAR(3),
    ADD COLUMN account_type VARCHAR(20);

UPDATE public.accounts
SET institution_id = (SELECT id FROM public.financial_institutions WHERE catalog_key = 'OTHER'),
    currency = 'BRL',
    account_type = 'CHECKING';

ALTER TABLE public.accounts
    ALTER COLUMN institution_id SET NOT NULL,
    ALTER COLUMN currency SET NOT NULL,
    ALTER COLUMN account_type SET NOT NULL,
    ADD CONSTRAINT fk_accounts_financial_institution
        FOREIGN KEY (institution_id) REFERENCES public.financial_institutions(id) ON DELETE RESTRICT,
    ADD CONSTRAINT ck_accounts_currency
        CHECK (char_length(currency) = 3 AND currency = upper(currency)),
    ADD CONSTRAINT ck_accounts_account_type
        CHECK (account_type IN ('CHECKING', 'SAVINGS', 'PAYMENT', 'BROKERAGE', 'OTHER'));

CREATE INDEX idx_accounts_institution_id ON public.accounts (institution_id);
CREATE INDEX idx_financial_institutions_active_name
    ON public.financial_institutions (active, short_name);
),
    CONSTRAINT ck_financial_institutions_source
        CHECK (catalog_source IN ('BCB_STR', 'INTERNAL'))
);

INSERT INTO public.financial_institutions
    (catalog_key, compe_code, ispb, short_name, name, participates_compe, catalog_source, source_updated_at)
VALUES
    ('OTHER', NULL, '99999999', 'Outra instituição', 'Outra instituição (cadastro não listado)', FALSE, 'INTERNAL', NULL),
    ('BCB-001', '001', '00000000', 'Banco do Brasil', 'Banco do Brasil S.A.', TRUE, 'BCB_STR', DATE '2026-12-18'),
    ('BCB-004', '004', '07237373', 'Banco do Nordeste', 'Banco do Nordeste do Brasil S.A.', TRUE, 'BCB_STR', DATE '2026-12-18'),
    ('BCB-007', '007', '33657248', 'BNDES', 'Banco Nacional de Desenvolvimento Econômico e Social', FALSE, 'BCB_STR', DATE '2026-12-18'),
    ('BCB-021', '021', '28127603', 'Banestes', 'Banco do Estado do Espírito Santo S.A.', TRUE, 'BCB_STR', DATE '2026-12-18'),
    ('BCB-033', '033', '90400888', 'Santander', 'Banco Santander (Brasil) S.A.', TRUE, 'BCB_STR', DATE '2026-12-18'),
    ('BCB-037', '037', '04902979', 'Banpará', 'Banco do Estado do Pará S.A.', TRUE, 'BCB_STR', DATE '2026-12-18'),
    ('BCB-041', '041', '92702067', 'Banrisul', 'Banco do Estado do Rio Grande do Sul S.A.', TRUE, 'BCB_STR', DATE '2026-12-18'),
    ('BCB-047', '047', '13009717', 'Banese', 'Banco do Estado de Sergipe S.A.', TRUE, 'BCB_STR', DATE '2026-12-18'),
    ('BCB-070', '070', '00000208', 'BRB', 'BRB - Banco de Brasília S.A.', TRUE, 'BCB_STR', DATE '2026-12-18'),
    ('BCB-077', '077', '00416968', 'Banco Inter', 'Banco Inter S.A.', TRUE, 'BCB_STR', DATE '2026-12-18'),
    ('BCB-104', '104', '00360305', 'Caixa Econômica Federal', 'Caixa Econômica Federal', TRUE, 'BCB_STR', DATE '2026-12-18'),
    ('BCB-237', '237', '60746948', 'Bradesco', 'Banco Bradesco S.A.', TRUE, 'BCB_STR', DATE '2026-12-18'),
    ('BCB-341', '341', '60701190', 'Itaú Unibanco', 'Itaú Unibanco S.A.', TRUE, 'BCB_STR', DATE '2026-12-18'),
    ('BCB-422', '422', '58160789', 'Banco Safra', 'Banco Safra S.A.', TRUE, 'BCB_STR', DATE '2026-12-18'),
    ('BCB-655', '655', '59588111', 'Banco BV', 'Banco BV S.A.', TRUE, 'BCB_STR', DATE '2026-12-18'),
    ('BCB-748', '748', '01181521', 'Sicredi', 'Banco Cooperativo Sicredi S.A.', TRUE, 'BCB_STR', DATE '2026-12-18'),
    ('BCB-756', '756', '02038232', 'Sicoob', 'Banco Cooperativo Sicoob S.A.', TRUE, 'BCB_STR', DATE '2026-12-18');

ALTER TABLE public.accounts
    ADD COLUMN institution_id UUID,
    ADD COLUMN currency VARCHAR(3),
    ADD COLUMN account_type VARCHAR(20);

UPDATE public.accounts
SET institution_id = (SELECT id FROM public.financial_institutions WHERE catalog_key = 'OTHER'),
    currency = 'BRL',
    account_type = 'CHECKING';

ALTER TABLE public.accounts
    ALTER COLUMN institution_id SET NOT NULL,
    ALTER COLUMN currency SET NOT NULL,
    ALTER COLUMN account_type SET NOT NULL,
    ADD CONSTRAINT fk_accounts_financial_institution
        FOREIGN KEY (institution_id) REFERENCES public.financial_institutions(id) ON DELETE RESTRICT,
    ADD CONSTRAINT ck_accounts_currency
        CHECK (currency ~ '^[A-Z]{3}$'),
    ADD CONSTRAINT ck_accounts_account_type
        CHECK (account_type IN ('CHECKING', 'SAVINGS', 'PAYMENT', 'BROKERAGE', 'OTHER'));

CREATE INDEX idx_accounts_institution_id ON public.accounts (institution_id);
CREATE INDEX idx_financial_institutions_active_name
    ON public.financial_institutions (active, short_name);
)
    CONSTRAINT ck_financial_institutions_source
        CHECK (catalog_source IN ('BCB_STR', 'INTERNAL'))
);

INSERT INTO public.financial_institutions
    (catalog_key, compe_code, ispb, short_name, name, participates_compe, catalog_source, source_updated_at)
VALUES
    ('OTHER', NULL, NULL, 'Outra instituição', 'Outra instituição (cadastro não listado)', FALSE, 'INTERNAL', NULL),
    ('BCB-001', '001', '00000000', 'Banco do Brasil', 'Banco do Brasil S.A.', TRUE, 'BCB_STR', DATE '2026-12-18'),
    ('BCB-004', '004', '07237373', 'Banco do Nordeste', 'Banco do Nordeste do Brasil S.A.', TRUE, 'BCB_STR', DATE '2026-12-18'),
    ('BCB-007', '007', '33657248', 'BNDES', 'Banco Nacional de Desenvolvimento Econômico e Social', FALSE, 'BCB_STR', DATE '2026-12-18'),
    ('BCB-021', '021', '28127603', 'Banestes', 'Banco do Estado do Espírito Santo S.A.', TRUE, 'BCB_STR', DATE '2026-12-18'),
    ('BCB-033', '033', '90400888', 'Santander', 'Banco Santander (Brasil) S.A.', TRUE, 'BCB_STR', DATE '2026-12-18'),
    ('BCB-037', '037', '04913711', 'Banpará', 'Banco do Estado do Pará S.A.', TRUE, 'BCB_STR', DATE '2026-12-18'),
    ('BCB-041', '041', '92702067', 'Banrisul', 'Banco do Estado do Rio Grande do Sul S.A.', TRUE, 'BCB_STR', DATE '2026-12-18'),
    ('BCB-047', '047', '13009717', 'Banese', 'Banco do Estado de Sergipe S.A.', TRUE, 'BCB_STR', DATE '2026-12-18'),
    ('BCB-070', '070', '00000208', 'BRB', 'BRB - Banco de Brasília S.A.', TRUE, 'BCB_STR', DATE '2026-12-18'),
    ('BCB-077', '077', '00416968', 'Banco Inter', 'Banco Inter S.A.', TRUE, 'BCB_STR', DATE '2026-12-18'),
    ('BCB-104', '104', '00360305', 'Caixa Econômica Federal', 'Caixa Econômica Federal', TRUE, 'BCB_STR', DATE '2026-12-18'),
    ('BCB-237', '237', '60746948', 'Bradesco', 'Banco Bradesco S.A.', TRUE, 'BCB_STR', DATE '2026-12-18'),
    ('BCB-341', '341', '60701190', 'Itaú Unibanco', 'Itaú Unibanco S.A.', TRUE, 'BCB_STR', DATE '2026-12-18'),
    ('BCB-422', '422', '58160789', 'Banco Safra', 'Banco Safra S.A.', TRUE, 'BCB_STR', DATE '2026-12-18'),
    ('BCB-655', '655', '59588111', 'Banco BV', 'Banco BV S.A.', TRUE, 'BCB_STR', DATE '2026-12-18'),
    ('BCB-748', '748', '01181521', 'Sicredi', 'Banco Cooperativo Sicredi S.A.', TRUE, 'BCB_STR', DATE '2026-12-18'),
    ('BCB-756', '756', '02038232', 'Sicoob', 'Banco Cooperativo Sicoob S.A.', TRUE, 'BCB_STR', DATE '2026-12-18');

ALTER TABLE public.accounts
    ADD COLUMN institution_id UUID,
    ADD COLUMN currency VARCHAR(3),
    ADD COLUMN account_type VARCHAR(20);

UPDATE public.accounts
SET institution_id = (SELECT id FROM public.financial_institutions WHERE catalog_key = 'OTHER'),
    currency = 'BRL',
    account_type = 'CHECKING';

ALTER TABLE public.accounts
    ALTER COLUMN institution_id SET NOT NULL,
    ALTER COLUMN currency SET NOT NULL,
    ALTER COLUMN account_type SET NOT NULL,
    ADD CONSTRAINT fk_accounts_financial_institution
        FOREIGN KEY (institution_id) REFERENCES public.financial_institutions(id) ON DELETE RESTRICT,
    ADD CONSTRAINT ck_accounts_currency
        CHECK (currency ~ '^[A-Z]{3}$'),
    ADD CONSTRAINT ck_accounts_account_type
        CHECK (account_type IN ('CHECKING', 'SAVINGS', 'PAYMENT', 'BROKERAGE', 'OTHER'));

CREATE INDEX idx_accounts_institution_id ON public.accounts (institution_id);
CREATE INDEX idx_financial_institutions_active_name
    ON public.financial_institutions (active, short_name);
),
    CONSTRAINT ck_financial_institutions_source
        CHECK (catalog_source IN ('BCB_STR', 'INTERNAL'))
);

INSERT INTO public.financial_institutions
    (catalog_key, compe_code, ispb, short_name, name, participates_compe, catalog_source, source_updated_at)
VALUES
    ('OTHER', NULL, '99999999', 'Outra instituição', 'Outra instituição (cadastro não listado)', FALSE, 'INTERNAL', NULL),
    ('BCB-001', '001', '00000000', 'Banco do Brasil', 'Banco do Brasil S.A.', TRUE, 'BCB_STR', DATE '2026-12-18'),
    ('BCB-004', '004', '07237373', 'Banco do Nordeste', 'Banco do Nordeste do Brasil S.A.', TRUE, 'BCB_STR', DATE '2026-12-18'),
    ('BCB-007', '007', '33657248', 'BNDES', 'Banco Nacional de Desenvolvimento Econômico e Social', FALSE, 'BCB_STR', DATE '2026-12-18'),
    ('BCB-021', '021', '28127603', 'Banestes', 'Banco do Estado do Espírito Santo S.A.', TRUE, 'BCB_STR', DATE '2026-12-18'),
    ('BCB-033', '033', '90400888', 'Santander', 'Banco Santander (Brasil) S.A.', TRUE, 'BCB_STR', DATE '2026-12-18'),
    ('BCB-037', '037', '04902979', 'Banpará', 'Banco do Estado do Pará S.A.', TRUE, 'BCB_STR', DATE '2026-12-18'),
    ('BCB-041', '041', '92702067', 'Banrisul', 'Banco do Estado do Rio Grande do Sul S.A.', TRUE, 'BCB_STR', DATE '2026-12-18'),
    ('BCB-047', '047', '13009717', 'Banese', 'Banco do Estado de Sergipe S.A.', TRUE, 'BCB_STR', DATE '2026-12-18'),
    ('BCB-070', '070', '00000208', 'BRB', 'BRB - Banco de Brasília S.A.', TRUE, 'BCB_STR', DATE '2026-12-18'),
    ('BCB-077', '077', '00416968', 'Banco Inter', 'Banco Inter S.A.', TRUE, 'BCB_STR', DATE '2026-12-18'),
    ('BCB-104', '104', '00360305', 'Caixa Econômica Federal', 'Caixa Econômica Federal', TRUE, 'BCB_STR', DATE '2026-12-18'),
    ('BCB-237', '237', '60746948', 'Bradesco', 'Banco Bradesco S.A.', TRUE, 'BCB_STR', DATE '2026-12-18'),
    ('BCB-341', '341', '60701190', 'Itaú Unibanco', 'Itaú Unibanco S.A.', TRUE, 'BCB_STR', DATE '2026-12-18'),
    ('BCB-422', '422', '58160789', 'Banco Safra', 'Banco Safra S.A.', TRUE, 'BCB_STR', DATE '2026-12-18'),
    ('BCB-655', '655', '59588111', 'Banco BV', 'Banco BV S.A.', TRUE, 'BCB_STR', DATE '2026-12-18'),
    ('BCB-748', '748', '01181521', 'Sicredi', 'Banco Cooperativo Sicredi S.A.', TRUE, 'BCB_STR', DATE '2026-12-18'),
    ('BCB-756', '756', '02038232', 'Sicoob', 'Banco Cooperativo Sicoob S.A.', TRUE, 'BCB_STR', DATE '2026-12-18');

ALTER TABLE public.accounts
    ADD COLUMN institution_id UUID,
    ADD COLUMN currency VARCHAR(3),
    ADD COLUMN account_type VARCHAR(20);

UPDATE public.accounts
SET institution_id = (SELECT id FROM public.financial_institutions WHERE catalog_key = 'OTHER'),
    currency = 'BRL',
    account_type = 'CHECKING';

ALTER TABLE public.accounts
    ALTER COLUMN institution_id SET NOT NULL,
    ALTER COLUMN currency SET NOT NULL,
    ALTER COLUMN account_type SET NOT NULL,
    ADD CONSTRAINT fk_accounts_financial_institution
        FOREIGN KEY (institution_id) REFERENCES public.financial_institutions(id) ON DELETE RESTRICT,
    ADD CONSTRAINT ck_accounts_currency
        CHECK (currency ~ '^[A-Z]{3}$'),
    ADD CONSTRAINT ck_accounts_account_type
        CHECK (account_type IN ('CHECKING', 'SAVINGS', 'PAYMENT', 'BROKERAGE', 'OTHER'));

CREATE INDEX idx_accounts_institution_id ON public.accounts (institution_id);
CREATE INDEX idx_financial_institutions_active_name
    ON public.financial_institutions (active, short_name);
