CREATE TABLE public.capital_flow_events (
    id uuid PRIMARY KEY,
    owner_id uuid NOT NULL REFERENCES public.app_users(id) ON DELETE RESTRICT,
    flow_type varchar(32) NOT NULL CHECK (flow_type IN ('NEW_MONEY', 'DEFINITIVE_EXIT')),
    effective_date date NOT NULL,
    currency varchar(3) NOT NULL,
    amount numeric(24, 2) NOT NULL CHECK (amount > 0),
    description varchar(500),
    reason varchar(500) NOT NULL,
    actor varchar(150) NOT NULL,
    created_at timestamptz(6) NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX idx_capital_flow_owner_date
    ON public.capital_flow_events(owner_id, currency, effective_date DESC, created_at DESC);

CREATE OR REPLACE FUNCTION public.prevent_capital_flow_event_mutation()
RETURNS trigger
LANGUAGE plpgsql
AS $$
BEGIN
    RAISE EXCEPTION 'capital_flow_events is append-only';
END;
$$;

CREATE TRIGGER trg_capital_flow_events_no_update_delete
BEFORE UPDATE OR DELETE ON public.capital_flow_events
FOR EACH ROW
EXECUTE FUNCTION public.prevent_capital_flow_event_mutation();

CREATE TRIGGER trg_capital_flow_events_no_truncate
BEFORE TRUNCATE ON public.capital_flow_events
FOR EACH STATEMENT
EXECUTE FUNCTION public.prevent_capital_flow_event_mutation();
