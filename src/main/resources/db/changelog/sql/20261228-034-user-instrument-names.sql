CREATE TABLE public.user_instrument_names (
    id uuid PRIMARY KEY,
    user_id uuid NOT NULL REFERENCES public.app_users(id) ON DELETE RESTRICT,
    instrument_id uuid NOT NULL REFERENCES public.investment_instruments(id) ON DELETE RESTRICT,
    personal_name varchar(150) NOT NULL CHECK (length(trim(personal_name)) > 0),
    created_at timestamptz NOT NULL,
    updated_at timestamptz NOT NULL,
    CONSTRAINT uk_user_instrument_name UNIQUE (user_id, instrument_id)
);

-- Preserve existing portfolio labels. When they differ, use the most recently
-- edited label as the initial personal name for that user and instrument.
INSERT INTO public.user_instrument_names (id, user_id, instrument_id, personal_name, created_at, updated_at)
SELECT DISTINCT ON (p.owner_id, a.instrument_id)
       gen_random_uuid(), p.owner_id, a.instrument_id, a.alias, a.created_at, a.updated_at
FROM public.portfolio_instrument_aliases a
JOIN public.portfolios p ON p.id = a.portfolio_id
ORDER BY p.owner_id, a.instrument_id, a.updated_at DESC, a.id DESC;
