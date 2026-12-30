-- Complete CVM fund, class and subclass catalogue with lossless source payloads.
CREATE TABLE cvm_funds (
    id_registro_fundo VARCHAR(100) PRIMARY KEY,
    cnpj_fundo VARCHAR(14),
    codigo_cvm VARCHAR(30),
    denominacao_social VARCHAR(500),
    situacao VARCHAR(100),
    data_registro DATE,
    data_constituicao DATE,
    data_cancelamento DATE,
    data_inicio_situacao DATE,
    source_data JSONB NOT NULL DEFAULT '{}'::jsonb,
    source_resource_url VARCHAR(1000),
    source_updated_at TIMESTAMPTZ,
    imported_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT ck_cvm_funds_cnpj CHECK (cnpj_fundo IS NULL OR cnpj_fundo ~ '^[0-9]{14}$')
);

CREATE UNIQUE INDEX uq_cvm_funds_cnpj ON cvm_funds (cnpj_fundo) WHERE cnpj_fundo IS NOT NULL;
CREATE INDEX ix_cvm_funds_name ON cvm_funds USING gin (to_tsvector('simple', coalesce(denominacao_social, '')));
CREATE INDEX ix_cvm_funds_status ON cvm_funds (situacao);

CREATE TABLE cvm_fund_classes (
    id_registro_classe VARCHAR(100) PRIMARY KEY,
    id_registro_fundo VARCHAR(100) NOT NULL REFERENCES cvm_funds(id_registro_fundo) ON DELETE CASCADE,
    cnpj_classe VARCHAR(14),
    codigo_cvm VARCHAR(30),
    denominacao_social VARCHAR(500),
    situacao VARCHAR(100),
    classificacao VARCHAR(250),
    classificacao_anbima VARCHAR(250),
    data_registro DATE,
    data_constituicao DATE,
    data_inicio DATE,
    data_inicio_situacao DATE,
    patrimonio_liquido NUMERIC(24, 8),
    data_patrimonio_liquido DATE,
    source_data JSONB NOT NULL DEFAULT '{}'::jsonb,
    source_resource_url VARCHAR(1000),
    source_updated_at TIMESTAMPTZ,
    imported_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT ck_cvm_fund_classes_cnpj CHECK (cnpj_classe IS NULL OR cnpj_classe ~ '^[0-9]{14}$')
);

CREATE UNIQUE INDEX uq_cvm_fund_classes_cnpj ON cvm_fund_classes (cnpj_classe) WHERE cnpj_classe IS NOT NULL;
CREATE INDEX ix_cvm_fund_classes_fund ON cvm_fund_classes (id_registro_fundo);
CREATE INDEX ix_cvm_fund_classes_name ON cvm_fund_classes USING gin (to_tsvector('simple', coalesce(denominacao_social, '')));
CREATE INDEX ix_cvm_fund_classes_status ON cvm_fund_classes (situacao);

CREATE TABLE cvm_fund_subclasses (
    id_subclasse VARCHAR(100) PRIMARY KEY,
    id_registro_classe VARCHAR(100) NOT NULL REFERENCES cvm_fund_classes(id_registro_classe) ON DELETE CASCADE,
    codigo_cvm VARCHAR(30),
    denominacao_social VARCHAR(500),
    situacao VARCHAR(100),
    forma_condominio VARCHAR(100),
    exclusivo BOOLEAN,
    publico_alvo VARCHAR(250),
    previdenciario BOOLEAN,
    exclusivo_inr BOOLEAN,
    exclusivo_previdencia_complementar BOOLEAN,
    data_constituicao DATE,
    data_inicio DATE,
    data_inicio_situacao DATE,
    source_data JSONB NOT NULL DEFAULT '{}'::jsonb,
    source_resource_url VARCHAR(1000),
    source_updated_at TIMESTAMPTZ,
    imported_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX ix_cvm_fund_subclasses_class ON cvm_fund_subclasses (id_registro_classe);
CREATE INDEX ix_cvm_fund_subclasses_name ON cvm_fund_subclasses USING gin (to_tsvector('simple', coalesce(denominacao_social, '')));
CREATE INDEX ix_cvm_fund_subclasses_status ON cvm_fund_subclasses (situacao);

-- CVM document catalogue and extraction metadata. Original files remain addressable by
-- their official URL or managed object-storage URI; extracted text is persisted for search.
CREATE TABLE cvm_fund_documents (
    id UUID PRIMARY KEY,
    dataset_id VARCHAR(100) NOT NULL,
    cvm_entity_type VARCHAR(20) NOT NULL,
    cvm_entity_id VARCHAR(100),
    cnpj VARCHAR(14),
    document_type VARCHAR(100) NOT NULL,
    document_title VARCHAR(500),
    reference_date DATE,
    publication_date DATE,
    original_url VARCHAR(1500) NOT NULL,
    storage_uri VARCHAR(1500),
    content_type VARCHAR(150),
    content_sha256 CHAR(64),
    extracted_text TEXT,
    extraction_status VARCHAR(30) NOT NULL DEFAULT 'PENDING',
    source_metadata JSONB NOT NULL DEFAULT '{}'::jsonb,
    imported_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uq_cvm_fund_document_source UNIQUE (dataset_id, original_url),
    CONSTRAINT ck_cvm_fund_document_entity_type CHECK (cvm_entity_type IN ('FUND', 'CLASS', 'SUBCLASS', 'UNKNOWN')),
    CONSTRAINT ck_cvm_fund_document_extraction_status CHECK (extraction_status IN ('PENDING', 'EXTRACTED', 'PARTIAL', 'FAILED', 'NOT_APPLICABLE')),
    CONSTRAINT ck_cvm_fund_document_cnpj CHECK (cnpj IS NULL OR cnpj ~ '^[0-9]{14}$')
);

CREATE INDEX ix_cvm_fund_documents_entity ON cvm_fund_documents (cvm_entity_type, cvm_entity_id);
CREATE INDEX ix_cvm_fund_documents_cnpj ON cvm_fund_documents (cnpj);
CREATE INDEX ix_cvm_fund_documents_type_date ON cvm_fund_documents (document_type, reference_date DESC);
