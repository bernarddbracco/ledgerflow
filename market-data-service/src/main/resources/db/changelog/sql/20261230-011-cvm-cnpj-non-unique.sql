-- CVM registration identifiers are the canonical keys. CNPJ values may be
-- shared by multiple historical/related registrations and must remain searchable,
-- but must not prevent otherwise distinct catalogue records from being imported.
DROP INDEX IF EXISTS uq_cvm_funds_cnpj;
CREATE INDEX IF NOT EXISTS ix_cvm_funds_cnpj ON cvm_funds (cnpj_fundo) WHERE cnpj_fundo IS NOT NULL;

-- Apply the same rule to classes: the CVM class registration ID is the key.
DROP INDEX IF EXISTS uq_cvm_fund_classes_cnpj;
CREATE INDEX IF NOT EXISTS ix_cvm_fund_classes_cnpj ON cvm_fund_classes (cnpj_classe) WHERE cnpj_classe IS NOT NULL;
