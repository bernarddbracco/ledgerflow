-- Existing Core records used NTN-B for the IPCA+ principal-only modality.
-- The canonical family code NTN-B is now reserved for semiannual-coupon NTN-B.
-- Preserve the existing instrument UUID and cascade the code rename through bond history.
UPDATE public.bonds b
SET code = 'NTN-B-PRINCIPAL'
FROM public.investment_instruments i
WHERE b.instrument_id = i.id
  AND i.asset_class = 'FIXED_INCOME'
  AND i.normalized_code = 'ntn-b'
  AND i.maturity_date = b.maturity_date
  AND lower(i.name) NOT LIKE '%juros%'
  AND lower(i.name) NOT LIKE '%semestral%'
  AND NOT EXISTS (
      SELECT 1 FROM public.investment_instruments target
      WHERE target.id <> i.id
        AND target.normalized_code = 'ntn-b-principal'
        AND target.maturity_date = i.maturity_date
  )
  AND NOT EXISTS (
      SELECT 1 FROM public.bonds target
      WHERE target.code = 'NTN-B-PRINCIPAL'
        AND target.maturity_date = b.maturity_date
  );

UPDATE public.investment_instruments i
SET code = 'NTN-B-PRINCIPAL',
    normalized_code = 'ntn-b-principal'
WHERE i.asset_class = 'FIXED_INCOME'
  AND i.normalized_code = 'ntn-b'
  AND i.maturity_date IS NOT NULL
  AND lower(i.name) NOT LIKE '%juros%'
  AND lower(i.name) NOT LIKE '%semestral%'
  AND EXISTS (
      SELECT 1 FROM public.bonds b
      WHERE b.instrument_id = i.id
        AND b.code = 'NTN-B-PRINCIPAL'
        AND b.maturity_date = i.maturity_date
  );
