-- Consolidated operational terms. Original rules remain authoritative in cvm_fund_rules.
CREATE TABLE cvm_fund_operational_rules (
 id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
 cvm_entity_type VARCHAR(20) NOT NULL,
 cvm_entity_id VARCHAR(100) NOT NULL,
 parent_entity_id VARCHAR(100),
 cnpj VARCHAR(14),
 fund_name VARCHAR(500) NOT NULL,
 official_code VARCHAR(50),
 entity_status VARCHAR(100),
 application_quotation_days INTEGER,
 application_quotation_day_basis VARCHAR(20) NOT NULL DEFAULT 'UNSPECIFIED',
 application_settlement_days INTEGER,
 application_settlement_day_basis VARCHAR(20) NOT NULL DEFAULT 'UNSPECIFIED',
 redemption_quotation_days INTEGER,
 redemption_quotation_day_basis VARCHAR(20) NOT NULL DEFAULT 'UNSPECIFIED',
 redemption_settlement_days INTEGER,
 redemption_settlement_day_basis VARCHAR(20) NOT NULL DEFAULT 'UNSPECIFIED',
 redemption_grace_period_days INTEGER,
 redemption_grace_period_day_basis VARCHAR(20) NOT NULL DEFAULT 'UNSPECIFIED',
 application_cutoff_time TIME,
 redemption_cutoff_time TIME,
 review_status VARCHAR(30) NOT NULL DEFAULT 'NO_RULES',
 source_rule_ids JSONB NOT NULL DEFAULT '[]'::jsonb,
 refreshed_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
 CONSTRAINT uq_cvm_fund_operational_entity UNIQUE (cvm_entity_type,cvm_entity_id),
 CONSTRAINT ck_cvm_operational_entity_type CHECK (cvm_entity_type IN ('FUND','CLASS','SUBCLASS')),
 CONSTRAINT ck_cvm_operational_cnpj CHECK (cnpj IS NULL OR cnpj ~ '^[0-9]{14}$'),
 CONSTRAINT ck_cvm_operational_review CHECK (review_status IN ('NO_RULES','PENDING_REVIEW','CONFIRMED','REJECTED')),
 CONSTRAINT ck_cvm_operational_day_basis CHECK (
  application_quotation_day_basis IN ('BUSINESS_DAYS','CALENDAR_DAYS','UNSPECIFIED') AND
  application_settlement_day_basis IN ('BUSINESS_DAYS','CALENDAR_DAYS','UNSPECIFIED') AND
  redemption_quotation_day_basis IN ('BUSINESS_DAYS','CALENDAR_DAYS','UNSPECIFIED') AND
  redemption_settlement_day_basis IN ('BUSINESS_DAYS','CALENDAR_DAYS','UNSPECIFIED') AND
  redemption_grace_period_day_basis IN ('BUSINESS_DAYS','CALENDAR_DAYS','UNSPECIFIED'))
);
CREATE INDEX ix_cvm_fund_operational_name ON cvm_fund_operational_rules (lower(fund_name));
CREATE INDEX ix_cvm_fund_operational_cnpj ON cvm_fund_operational_rules (cnpj);
CREATE INDEX ix_cvm_fund_operational_review ON cvm_fund_operational_rules (review_status,fund_name);

CREATE OR REPLACE FUNCTION refresh_cvm_fund_operational_rules()
RETURNS void LANGUAGE plpgsql AS $$
BEGIN
 INSERT INTO cvm_fund_operational_rules (
  cvm_entity_type,cvm_entity_id,parent_entity_id,cnpj,fund_name,official_code,entity_status,
  application_quotation_days,application_quotation_day_basis,
  application_settlement_days,application_settlement_day_basis,
  redemption_quotation_days,redemption_quotation_day_basis,
  redemption_settlement_days,redemption_settlement_day_basis,
  redemption_grace_period_days,redemption_grace_period_day_basis,
  application_cutoff_time,redemption_cutoff_time,review_status,source_rule_ids,refreshed_at
 )
 WITH entities AS (
  SELECT 'FUND'::varchar entity_type,f.id_registro_fundo entity_id,NULL::varchar parent_id,
   f.cnpj_fundo cnpj,f.denominacao_social name,f.codigo_cvm official_code,f.situacao status FROM cvm_funds f
  UNION ALL
  SELECT 'CLASS',c.id_registro_classe,c.id_registro_fundo,c.cnpj_classe,c.denominacao_social,c.codigo_cvm,c.situacao FROM cvm_fund_classes c
  UNION ALL
  SELECT 'SUBCLASS',s.id_subclasse,s.id_registro_classe,c.cnpj_classe,s.denominacao_social,s.codigo_cvm,s.situacao
   FROM cvm_fund_subclasses s JOIN cvm_fund_classes c ON c.id_registro_classe=s.id_registro_classe
 ), agg AS (
  SELECT e.entity_type,e.entity_id,
   (max(r.value_numeric) FILTER(WHERE r.rule_code='applicationQuotation' AND r.review_status='CONFIRMED'))::integer aq,
   max(r.unit) FILTER(WHERE r.rule_code='applicationQuotation' AND r.review_status='CONFIRMED') aqb,
   (max(r.value_numeric) FILTER(WHERE r.rule_code='applicationSettlement' AND r.review_status='CONFIRMED'))::integer als,
   max(r.unit) FILTER(WHERE r.rule_code='applicationSettlement' AND r.review_status='CONFIRMED') alsb,
   (max(r.value_numeric) FILTER(WHERE r.rule_code='redemptionQuotation' AND r.review_status='CONFIRMED'))::integer rq,
   max(r.unit) FILTER(WHERE r.rule_code='redemptionQuotation' AND r.review_status='CONFIRMED') rqb,
   (max(r.value_numeric) FILTER(WHERE r.rule_code='redemptionSettlement' AND r.review_status='CONFIRMED'))::integer rs,
   max(r.unit) FILTER(WHERE r.rule_code='redemptionSettlement' AND r.review_status='CONFIRMED') rsb,
   (max(r.value_numeric) FILTER(WHERE r.rule_code='redemptionGracePeriod' AND r.review_status='CONFIRMED'))::integer grace,
   max(r.unit) FILTER(WHERE r.rule_code='redemptionGracePeriod' AND r.review_status='CONFIRMED') graceb,
   max(r.value_text) FILTER(WHERE r.rule_code='applicationCutoffTime' AND r.review_status='CONFIRMED') appcut,
   max(r.value_text) FILTER(WHERE r.rule_code='redemptionCutoffTime' AND r.review_status='CONFIRMED') redcut,
   coalesce(jsonb_agg(r.id) FILTER(WHERE r.id IS NOT NULL),'[]'::jsonb) ruleids,
   CASE WHEN bool_or(r.review_status='CONFIRMED') THEN 'CONFIRMED'
        WHEN bool_or(r.review_status='PENDING_REVIEW') THEN 'PENDING_REVIEW'
        WHEN bool_or(r.id IS NOT NULL) THEN 'REJECTED' ELSE 'NO_RULES' END rev
   FROM entities e LEFT JOIN cvm_fund_rules r
    ON r.cvm_entity_type=e.entity_type AND (r.cvm_entity_id=e.entity_id OR (e.entity_type='FUND' AND r.cnpj=e.cnpj))
   GROUP BY e.entity_type,e.entity_id
 )
 SELECT e.entity_type,e.entity_id,e.parent_id,e.cnpj,e.name,e.official_code,e.status,
  a.aq,coalesce(a.aqb,'UNSPECIFIED'),a.als,coalesce(a.alsb,'UNSPECIFIED'),
  a.rq,coalesce(a.rqb,'UNSPECIFIED'),a.rs,coalesce(a.rsb,'UNSPECIFIED'),
  a.grace,coalesce(a.graceb,'UNSPECIFIED'),
  CASE WHEN a.appcut ~ '^([01][0-9]|2[0-3]):[0-5][0-9]$' THEN a.appcut::time END,
  CASE WHEN a.redcut ~ '^([01][0-9]|2[0-3]):[0-5][0-9]$' THEN a.redcut::time END,
  coalesce(a.rev,'NO_RULES'),coalesce(a.ruleids,'[]'::jsonb),CURRENT_TIMESTAMP
 FROM entities e LEFT JOIN agg a USING(entity_type,entity_id)
 ON CONFLICT(cvm_entity_type,cvm_entity_id) DO UPDATE SET
  parent_entity_id=EXCLUDED.parent_entity_id,cnpj=EXCLUDED.cnpj,fund_name=EXCLUDED.fund_name,
  official_code=EXCLUDED.official_code,entity_status=EXCLUDED.entity_status,
  application_quotation_days=EXCLUDED.application_quotation_days,
  application_quotation_day_basis=EXCLUDED.application_quotation_day_basis,
  application_settlement_days=EXCLUDED.application_settlement_days,
  application_settlement_day_basis=EXCLUDED.application_settlement_day_basis,
  redemption_quotation_days=EXCLUDED.redemption_quotation_days,
  redemption_quotation_day_basis=EXCLUDED.redemption_quotation_day_basis,
  redemption_settlement_days=EXCLUDED.redemption_settlement_days,
  redemption_settlement_day_basis=EXCLUDED.redemption_settlement_day_basis,
  redemption_grace_period_days=EXCLUDED.redemption_grace_period_days,
  redemption_grace_period_day_basis=EXCLUDED.redemption_grace_period_day_basis,
  application_cutoff_time=EXCLUDED.application_cutoff_time,
  redemption_cutoff_time=EXCLUDED.redemption_cutoff_time,
  review_status=EXCLUDED.review_status,source_rule_ids=EXCLUDED.source_rule_ids,refreshed_at=CURRENT_TIMESTAMP;
END $$;
SELECT refresh_cvm_fund_operational_rules();
