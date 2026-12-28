ALTER TABLE public.portfolios ADD COLUMN country_code varchar(2);
ALTER TABLE public.portfolios ADD CONSTRAINT ck_portfolios_country_code CHECK (country_code IS NULL OR country_code ~ '^[A-Z]{2}$');
ALTER TABLE public.bonds ADD COLUMN business_day_convention varchar(30);
ALTER TABLE public.bonds ADD CONSTRAINT ck_bonds_business_day_convention CHECK (business_day_convention IS NULL OR business_day_convention IN ('FOLLOWING', 'MODIFIED_FOLLOWING', 'PRECEDING'));
