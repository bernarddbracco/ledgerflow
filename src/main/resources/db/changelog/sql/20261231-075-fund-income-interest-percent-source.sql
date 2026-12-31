ALTER TABLE public.fund_income_events
    ADD COLUMN interest_percent_mode varchar(20) NOT NULL DEFAULT 'MANUAL',
    ADD COLUMN interest_percent_rule_id uuid REFERENCES public.fund_rules(id);

ALTER TABLE public.fund_income_events
    ADD CONSTRAINT ck_fund_income_event_interest_percent_mode
        CHECK (interest_percent_mode IN ('MANUAL', 'FUND_RULE')),
    ADD CONSTRAINT ck_fund_income_event_interest_percent_rule
        CHECK ((interest_percent_mode = 'FUND_RULE' AND interest_percent_rule_id IS NOT NULL)
            OR (interest_percent_mode = 'MANUAL' AND interest_percent_rule_id IS NULL));
