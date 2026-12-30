DROP TRIGGER IF EXISTS immutable_instrument_code ON public.investment_instruments;
DROP FUNCTION IF EXISTS public.prevent_instrument_code_change();

ALTER TABLE public.bond_coupon_schedule
    DROP CONSTRAINT IF EXISTS fk_bond_coupon_schedule_bond;
ALTER TABLE public.bond_coupon_schedule
    ADD CONSTRAINT fk_bond_coupon_schedule_bond
    FOREIGN KEY (code, maturity_date)
    REFERENCES public.bonds(code, maturity_date)
    ON UPDATE CASCADE ON DELETE RESTRICT;

ALTER TABLE public.bond_coupon_schedule_audit_logs
    DROP CONSTRAINT IF EXISTS fk_bond_coupon_audit_bond;
ALTER TABLE public.bond_coupon_schedule_audit_logs
    ADD CONSTRAINT fk_bond_coupon_audit_bond
    FOREIGN KEY (code, maturity_date)
    REFERENCES public.bonds(code, maturity_date)
    ON UPDATE CASCADE ON DELETE RESTRICT;
