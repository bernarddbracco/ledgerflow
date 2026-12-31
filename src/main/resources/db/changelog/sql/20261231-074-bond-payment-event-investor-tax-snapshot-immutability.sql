CREATE OR REPLACE FUNCTION public.prevent_bond_payment_portfolio_allocation_mutation()
RETURNS trigger
LANGUAGE plpgsql
AS $$
BEGIN
    IF TG_OP = 'DELETE' THEN
        RAISE EXCEPTION 'Bond payment event portfolio allocations cannot be deleted';
    END IF;
    IF NEW.id IS DISTINCT FROM OLD.id
       OR NEW.owner_id IS DISTINCT FROM OLD.owner_id
       OR NEW.event_id IS DISTINCT FROM OLD.event_id
       OR NEW.portfolio_id IS DISTINCT FROM OLD.portfolio_id
       OR NEW.eligible_quantity IS DISTINCT FROM OLD.eligible_quantity
       OR NEW.interest_amount IS DISTINCT FROM OLD.interest_amount
       OR NEW.principal_amortized_amount IS DISTINCT FROM OLD.principal_amortized_amount
       OR NEW.principal_redeemed_amount IS DISTINCT FROM OLD.principal_redeemed_amount
       OR NEW.realized_loss IS DISTINCT FROM OLD.realized_loss
       OR NEW.gross_cash_amount IS DISTINCT FROM OLD.gross_cash_amount
       OR NEW.calculated_ir IS DISTINCT FROM OLD.calculated_ir
       OR NEW.calculated_iof IS DISTINCT FROM OLD.calculated_iof
       OR NEW.tax_treatment_code IS DISTINCT FROM OLD.tax_treatment_code
       OR NEW.tax_collection_mode IS DISTINCT FROM OLD.tax_collection_mode
       OR NEW.investor_tax_profile_snapshot IS DISTINCT FROM OLD.investor_tax_profile_snapshot
       OR NEW.quantity_before IS DISTINCT FROM OLD.quantity_before
       OR NEW.quantity_after IS DISTINCT FROM OLD.quantity_after
       OR NEW.cost_basis_before IS DISTINCT FROM OLD.cost_basis_before
       OR NEW.cost_basis_after IS DISTINCT FROM OLD.cost_basis_after
       OR NEW.interest_cash_entry_id IS DISTINCT FROM OLD.interest_cash_entry_id
       OR NEW.principal_cash_entry_id IS DISTINCT FROM OLD.principal_cash_entry_id
       OR NEW.created_at IS DISTINCT FROM OLD.created_at THEN
        RAISE EXCEPTION 'Bond payment event allocation financial facts are immutable';
    END IF;
    RETURN NEW;
END;
$$;

