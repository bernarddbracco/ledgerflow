ALTER TABLE public.listed_asset_corporate_actions
    ADD COLUMN interest_percent numeric(9, 6),
    ADD COLUMN interest_amount_per_unit numeric(24, 8);

ALTER TABLE public.listed_asset_corporate_actions
    ADD CONSTRAINT ck_listed_asset_corporate_action_interest_component
        CHECK (
            (interest_percent IS NULL AND interest_amount_per_unit IS NULL)
            OR
            (event_type IN ('DIVIDEND', 'JCP', 'BONUS_CASH', 'CAPITAL_REDUCTION')
                AND interest_percent BETWEEN 0 AND 100
                AND interest_amount_per_unit >= 0
                AND amount_per_unit > 0)
        );
