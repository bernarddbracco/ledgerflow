ALTER TABLE investment_instruments
    ADD COLUMN IF NOT EXISTS cvm_cnpj VARCHAR(14);

ALTER TABLE investment_instruments
    ADD CONSTRAINT ck_investment_instruments_cvm_cnpj
    CHECK (cvm_cnpj IS NULL OR cvm_cnpj ~ '^[0-9]{14}$');

CREATE UNIQUE INDEX IF NOT EXISTS uq_investment_instruments_cvm_cnpj
    ON investment_instruments (cvm_cnpj)
    WHERE cvm_cnpj IS NOT NULL;
