package com.bracco.ledgerflow.bond;

import com.bracco.ledgerflow.bond.dto.BondCouponAuditResponse;
import com.bracco.ledgerflow.bond.dto.BondCouponInput;
import com.bracco.ledgerflow.bond.dto.BondCouponResponse;
import com.bracco.ledgerflow.bond.dto.BondCouponUpdateRequest;
import com.bracco.ledgerflow.bond.dto.BondResponse;
import com.bracco.ledgerflow.bond.dto.CreateBondRequest;
import com.bracco.ledgerflow.instrument.AssetClass;
import com.bracco.ledgerflow.instrument.InstrumentService;
import com.bracco.ledgerflow.instrument.InstrumentAlreadyExistsException;
import com.bracco.ledgerflow.instrument.InvestmentInstrument;
import com.bracco.ledgerflow.instrument.dto.InstrumentResponse;
import com.bracco.ledgerflow.investment.ContractedRateUnit;
import com.bracco.ledgerflow.investment.FixedIncomeContractTerms;
import com.bracco.ledgerflow.user.User;
import com.github.f4b6a3.uuid.UuidCreator;
import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class BondService {
    private static final Set<String> AMORTIZATION_BASES = Set.of("ISSUE_VALUE", "COUPON_DATE_VALUE");
    private static final Set<String> BOND_CATEGORIES = Set.of("GOVERNMENT", "CORPORATE", "SUPRANATIONAL", "MUNICIPAL", "OTHER");
    private static final Set<String> TAX_INCENTIVES = Set.of("NONE", "LAW_12431_DEBENTURE");
    private final InstrumentService instrumentService;
    private final JdbcTemplate jdbc;

    public BondService(InstrumentService instrumentService, JdbcTemplate jdbc) {
        this.instrumentService = instrumentService;
        this.jdbc = jdbc;
    }

    @Transactional
    public BondResponse create(CreateBondRequest request, User actor) {
        requireActor(actor);
        if (request.maturityDate() == null) throw new IllegalArgumentException("Bond maturity date is required");
        if (request.couponPaymentsPerYear() != null
                && !Set.of(0, 1, 2, 4, 6, 12).contains(request.couponPaymentsPerYear())) {
            throw new IllegalArgumentException("Coupon frequency must be 0, 1, 2, 4, 6 or 12 per year");
        }
        FixedIncomeContractTerms terms = new FixedIncomeContractTerms(
                request.indexer(), request.contractedRate(),
                request.contractedRateUnit() == null || request.contractedRateUnit().isBlank()
                        ? null : ContractedRateUnit.valueOf(request.contractedRateUnit()),
                request.issueDate(), request.accrualStartDate(), request.maturityDate(),
                request.couponPaymentsPerYear(), request.preFixedRatePercent(),
                request.yieldDayBasis(), request.yieldRateConvention(),
                request.dayCountConvention(), request.amortizationType());
        terms.validate(request.maturityDate());

        InvestmentInstrument instrument;
        if (request.instrumentId() != null) {
            instrument = instrumentService.getById(request.instrumentId());
            if (instrument.getAssetClass() != AssetClass.FIXED_INCOME || instrument.getMaturityDate() != null) {
                throw new IllegalArgumentException("Only a legacy fixed-income instrument without maturity can be converted into a Bond");
            }
            instrument = instrumentService.updateForUser(request.instrumentId(), request.code(), request.name(),
                    AssetClass.FIXED_INCOME, request.currency(), request.isin(), request.issuer(),
                    request.exchange(), request.maturityDate(), null, null, actor.getId());
        } else {
            instrument = instrumentService.create(
                    request.code(), request.name(), AssetClass.FIXED_INCOME,
                    request.currency(), request.isin(), request.issuer(), request.exchange(),
                    request.maturityDate(), null, null);
        }
        applyIssuer(request.issuerId(), instrument.getId());
        String code = instrument.getCode();
        Integer exists = jdbc.queryForObject(
                "SELECT COUNT(*) FROM public.bonds WHERE code = ? AND maturity_date = ?",
                Integer.class, code, request.maturityDate());
        if (exists != null && exists > 0) {
            throw new InstrumentAlreadyExistsException(code + " / " + request.maturityDate());
        }

        jdbc.update("""
                INSERT INTO public.bonds
                    (code, maturity_date, instrument_id, indexer, contracted_rate, contracted_rate_unit,
                     issue_date, accrual_start_date, coupon_payments_per_year, pre_fixed_rate_percent,
                     yield_day_basis, yield_rate_convention, day_count_convention, amortization_type, amortization_basis, business_day_convention,
                     issuer_country_code, bond_category, brazilian_tax_incentive)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """,
                code, request.maturityDate(), instrument.getId(), terms.normalizedIndexer(),
                request.contractedRate(), terms.contractedRateUnit() == null ? null : terms.contractedRateUnit().name(),
                request.issueDate(), request.accrualStartDate(), request.couponPaymentsPerYear(),
                request.preFixedRatePercent(), request.yieldDayBasis(), request.yieldRateConvention(),
                terms.normalizedDayCountConvention(), terms.normalizedAmortizationType(), BondPaymentScheduleGenerator.normalizeBasis(request.amortizationBasis()),
                BondPaymentScheduleGenerator.normalizeBusinessDayConvention(request.businessDayConvention()),
                normalizeCountry(request.issuerCountryCode()), normalizeChoice(request.bondCategory(), "OTHER", BOND_CATEGORIES, "bond category"),
                normalizeChoice(request.brazilianTaxIncentive(), "NONE", TAX_INCENTIVES, "Brazilian tax incentive"));

        List<BondCouponInput> coupons = request.coupons();
        if (coupons == null || coupons.isEmpty()) {
            coupons = request.issueDate() != null && request.accrualStartDate() != null
                    && request.couponPaymentsPerYear() != null
                    ? generateDefaultSchedule(request) : List.of();
        }
        coupons = normalizeSchedule(coupons, request.maturityDate(), request.amortizationBasis());
        validateSchedule(coupons, request.accrualStartDate() != null
                ? request.accrualStartDate() : request.issueDate(), request.maturityDate(), request.amortizationBasis());
        int number = 1;
        for (BondCouponInput coupon : coupons) {
            UUID couponId = insertCoupon(code, request.maturityDate(), number++, coupon);
            recordCouponCreated(code, request.maturityDate(), couponId, actor, coupon);
        }
        return get(code, request.maturityDate(), actor.getId());
    }

    @Transactional
    public BondResponse update(String code, LocalDate maturityDate, CreateBondRequest request, User actor) {
        requireActor(actor);
        BondResponse current = get(code, maturityDate);
        if (!maturityDate.equals(request.maturityDate())) {
            throw new IllegalArgumentException("Bond maturity date identifies the bond and cannot be changed");
        }
        boolean scheduleConfigurationChanged =
                !java.util.Objects.equals(current.issueDate(), request.issueDate())
                || !java.util.Objects.equals(current.accrualStartDate(), request.accrualStartDate())
                || !java.util.Objects.equals(current.couponPaymentsPerYear(), request.couponPaymentsPerYear())
                || !java.util.Objects.equals(current.amortizationType(), request.amortizationType())
                || !java.util.Objects.equals(current.amortizationBasis(),
                        BondPaymentScheduleGenerator.normalizeBasis(request.amortizationBasis()));
        if (!current.coupons().isEmpty() && scheduleConfigurationChanged) {
            throw new IllegalArgumentException(
                    "Issue/accrual dates, coupon frequency and amortization type cannot change after the schedule is confirmed. Edit the existing payment rows instead.");
        }
        FixedIncomeContractTerms terms = new FixedIncomeContractTerms(
                request.indexer(), request.contractedRate(),
                request.contractedRateUnit() == null || request.contractedRateUnit().isBlank()
                        ? null : ContractedRateUnit.valueOf(request.contractedRateUnit()),
                request.issueDate(), request.accrualStartDate(), request.maturityDate(),
                request.couponPaymentsPerYear(), request.preFixedRatePercent(),
                request.yieldDayBasis(), request.yieldRateConvention(),
                request.dayCountConvention(), request.amortizationType());
        terms.validate(maturityDate);
        instrumentService.updateForUser(current.instrument().id(), request.code(), request.name(), AssetClass.FIXED_INCOME,
                request.currency(), request.isin(), request.issuer(), request.exchange(), maturityDate, null, null, actor.getId());
        applyIssuer(request.issuerId(), current.instrument().id());
        if (!current.instrument().code().equalsIgnoreCase(request.code())) {
            jdbc.update("UPDATE public.bonds SET code = ? WHERE code = ? AND maturity_date = ?",
                    request.code().trim().toUpperCase(), code, maturityDate);
        }
        String updatedCode = request.code().trim().toUpperCase();
        jdbc.update("""
                UPDATE public.bonds
                SET indexer = ?, contracted_rate = ?, contracted_rate_unit = ?, issue_date = ?,
                    accrual_start_date = ?, coupon_payments_per_year = ?, pre_fixed_rate_percent = ?,
                    yield_day_basis = ?, yield_rate_convention = ?, day_count_convention = ?,
                    amortization_type = ?, amortization_basis = ?, business_day_convention = ?,
                    issuer_country_code = ?, bond_category = ?, brazilian_tax_incentive = ?, updated_at = CURRENT_TIMESTAMP
                WHERE code = ? AND maturity_date = ?
                """,
                terms.normalizedIndexer(), request.contractedRate(),
                terms.contractedRateUnit() == null ? null : terms.contractedRateUnit().name(),
                request.issueDate(), request.accrualStartDate(), request.couponPaymentsPerYear(),
                request.preFixedRatePercent(), request.yieldDayBasis(), request.yieldRateConvention(),
                terms.normalizedDayCountConvention(), terms.normalizedAmortizationType(),
                BondPaymentScheduleGenerator.normalizeBasis(request.amortizationBasis()),
                BondPaymentScheduleGenerator.normalizeBusinessDayConvention(request.businessDayConvention()),
                normalizeCountry(request.issuerCountryCode()), normalizeChoice(request.bondCategory(), "OTHER", BOND_CATEGORIES, "bond category"),
                normalizeChoice(request.brazilianTaxIncentive(), "NONE", TAX_INCENTIVES, "Brazilian tax incentive"),
                updatedCode, maturityDate);
        if (current.coupons().isEmpty()) {
            List<BondCouponInput> coupons = request.coupons();
            if (coupons == null || coupons.isEmpty()) {
                coupons = request.issueDate() != null && request.accrualStartDate() != null
                        && request.couponPaymentsPerYear() != null
                        ? generateDefaultSchedule(request) : List.of();
            }
            coupons = normalizeSchedule(coupons, maturityDate, request.amortizationBasis());
            validateSchedule(coupons, request.accrualStartDate() != null
                    ? request.accrualStartDate() : request.issueDate(), maturityDate, request.amortizationBasis());
            int number = 1;
            for (BondCouponInput coupon : coupons) {
                UUID couponId = insertCoupon(updatedCode, maturityDate, number++, coupon);
                recordCouponCreated(updatedCode, maturityDate, couponId, actor, coupon);
            }
        }
        return get(updatedCode, maturityDate, actor.getId());
    }

    @Transactional(readOnly = true)
    public List<BondResponse> list() {
        List<Object[]> rows = jdbc.query("""
                SELECT b.code, b.maturity_date
                FROM public.bonds b
                ORDER BY b.code, b.maturity_date
                """, (rs, row) -> new Object[]{rs.getString(1), rs.getObject(2, LocalDate.class)});
        return rows.stream().map(row -> get((String) row[0], (LocalDate) row[1])).toList();
    }

    @Transactional(readOnly = true)
    public BondResponse get(String code, LocalDate maturityDate) {
        return get(code, maturityDate, null);
    }

    @Transactional(readOnly = true)
    public BondResponse get(String code, LocalDate maturityDate, UUID userId) {
        BondRow bond;
        try {
            bond = jdbc.queryForObject("""
                SELECT b.instrument_id, b.indexer, b.contracted_rate, b.contracted_rate_unit,
                       b.issue_date, b.accrual_start_date, b.maturity_date, b.coupon_payments_per_year,
                       b.pre_fixed_rate_percent, b.yield_day_basis, b.yield_rate_convention,
                       b.day_count_convention, b.amortization_type, b.amortization_basis, b.business_day_convention,
                       b.issuer_country_code, b.bond_category, b.brazilian_tax_incentive
                FROM public.bonds b
                WHERE b.code = ? AND b.maturity_date = ?
                """, (rs, row) -> new BondRow(
                rs.getObject("instrument_id", UUID.class), rs.getString("indexer"),
                rs.getBigDecimal("contracted_rate"), rs.getString("contracted_rate_unit"),
                rs.getObject("issue_date", LocalDate.class), rs.getObject("accrual_start_date", LocalDate.class),
                rs.getObject("maturity_date", LocalDate.class), (Integer) rs.getObject("coupon_payments_per_year"),
                rs.getBigDecimal("pre_fixed_rate_percent"), rs.getString("yield_day_basis"),
                rs.getString("yield_rate_convention"), rs.getString("day_count_convention"),
                rs.getString("amortization_type"), rs.getString("amortization_basis"),
                rs.getString("business_day_convention"), rs.getString("issuer_country_code"),
                rs.getString("bond_category"), rs.getString("brazilian_tax_incentive")), code, maturityDate);
        } catch (EmptyResultDataAccessException exception) {
            throw new BondNotFoundException(code, maturityDate);
        }
        InvestmentInstrument instrument = instrumentService.getById(bond.instrumentId());
        boolean editable = userId != null && instrumentService.isEditableByUser(instrument.getId(), userId);
        return new BondResponse(InstrumentResponse.from(instrument, null, editable), bond.indexer(), bond.contractedRate(),
                bond.contractedRateUnit(), bond.issueDate(), bond.accrualStartDate(), bond.maturityDate(),
                bond.couponPaymentsPerYear(), bond.preFixedRatePercent(), bond.yieldDayBasis(),
                bond.yieldRateConvention(), bond.dayCountConvention(), bond.amortizationType(), bond.amortizationBasis(),
                bond.businessDayConvention(), bond.issuerCountryCode(), bond.bondCategory(),
                bond.brazilianTaxIncentive(), listCoupons(code, maturityDate));
    }

    @Transactional(readOnly = true)
    public List<BondCouponResponse> listCoupons(String code, LocalDate maturityDate) {
        return jdbc.query("""
                SELECT id, code, maturity_date, coupon_number, payment_date,
                       amortization_percent, interest_reincorporated
                FROM public.bond_coupon_schedule
                WHERE code = ? AND maturity_date = ?
                ORDER BY coupon_number
                """, (rs, row) -> mapCoupon(rs), code, maturityDate);
    }

    @Transactional
    public BondCouponResponse updateCoupon(
            String code, LocalDate maturityDate, UUID couponId, User actor, BondCouponUpdateRequest request) {
        if (actor == null || actor.getId() == null) throw new IllegalArgumentException("Authenticated user is required");
        BondResponse bond = get(code, maturityDate);
        LocalDate start = bond.accrualStartDate() != null ? bond.accrualStartDate() : bond.issueDate();
        if (request.paymentDate().isAfter(maturityDate)
                || (start != null && !request.paymentDate().isAfter(start))) {
            throw new IllegalArgumentException("Payment date must be after the accrual start and on or before maturity");
        }
        java.util.Map<String, Object> previous;
        try {
            previous = jdbc.queryForMap("""
                    SELECT coupon_number, payment_date, amortization_percent, interest_reincorporated
                    FROM public.bond_coupon_schedule
                    WHERE id = ? AND code = ? AND maturity_date = ?
                    """, couponId, code, maturityDate);
        } catch (EmptyResultDataAccessException exception) {
            throw new BondCouponNotFoundException(couponId);
        }
        int couponNumber = ((Number) previous.get("coupon_number")).intValue();
        Integer lastCouponNumber = jdbc.queryForObject("""
                SELECT MAX(coupon_number) FROM public.bond_coupon_schedule
                WHERE code = ? AND maturity_date = ?
                """, Integer.class, code, maturityDate);
        if (lastCouponNumber != null && couponNumber == lastCouponNumber
                && !request.paymentDate().equals(maturityDate)) {
            throw new IllegalArgumentException("The final payment must remain on the bond maturity date");
        }
        if (lastCouponNumber != null && couponNumber < lastCouponNumber
                && !request.paymentDate().isBefore(maturityDate)) {
            throw new IllegalArgumentException("Only the final payment can occur on maturity");
        }
        Integer outOfOrder = jdbc.queryForObject("""
                SELECT COUNT(*) FROM public.bond_coupon_schedule
                WHERE code = ? AND maturity_date = ?
                  AND ((coupon_number < ? AND payment_date >= ?)
                    OR (coupon_number > ? AND payment_date <= ?))
                """, Integer.class, code, maturityDate, couponNumber, request.paymentDate(),
                couponNumber, request.paymentDate());
        if (outOfOrder != null && outOfOrder > 0) {
            throw new IllegalArgumentException("Payment dates must remain in chronological order");
        }
        Integer duplicate = jdbc.queryForObject("""
                SELECT COUNT(*) FROM public.bond_coupon_schedule
                WHERE code = ? AND maturity_date = ? AND payment_date = ? AND id <> ?
                """, Integer.class, code, maturityDate, request.paymentDate(), couponId);
        if (duplicate != null && duplicate > 0) throw new IllegalArgumentException("Another payment already uses this date");
        if (request.amortizationPercent() == null || request.amortizationPercent().signum() < 0
                || request.amortizationPercent().compareTo(new BigDecimal("100")) > 0) {
            throw new IllegalArgumentException("Amortization percentage must be between 0 and 100");
        }
        BigDecimal otherAmortization = jdbc.queryForObject("""
                SELECT COALESCE(SUM(amortization_percent), 0)
                FROM public.bond_coupon_schedule WHERE code = ? AND maturity_date = ? AND id <> ?
                """, BigDecimal.class, code, maturityDate, couponId);
        if ("ISSUE_VALUE".equals(bond.amortizationBasis())
                && otherAmortization.add(request.amortizationPercent()).compareTo(new BigDecimal("100")) > 0) {
            throw new IllegalArgumentException("Total amortization based on issue value cannot exceed 100%");
        }
        if ("COUPON_DATE_VALUE".equals(bond.amortizationBasis())
                && couponNumber == lastCouponNumber && request.amortizationPercent().compareTo(new BigDecimal("100")) != 0) {
            throw new IllegalArgumentException("The maturity payment must amortize 100% of the outstanding principal");
        }
        jdbc.update("""
                UPDATE public.bond_coupon_schedule
                SET payment_date = ?, amortization_percent = ?,
                    interest_reincorporated = ?, updated_at = CURRENT_TIMESTAMP
                WHERE id = ? AND code = ? AND maturity_date = ?
                """, request.paymentDate(), request.amortizationPercent(),
                request.interestReincorporated(), couponId, code, maturityDate);
        jdbc.update("""
                INSERT INTO public.bond_coupon_schedule_audit_logs
                    (id, code, maturity_date, coupon_id, action, changed_by_user_id, previous_values, new_values)
                VALUES (?, ?, ?, ?, 'UPDATED', ?, jsonb_build_object(
                    'paymentDate', ?, 'amortizationPercent', ?, 'interestReincorporated', ?),
                    jsonb_build_object(
                    'paymentDate', ?, 'amortizationPercent', ?, 'interestReincorporated', ?))
                """,
                UuidCreator.getTimeOrderedEpoch(), code, maturityDate, couponId, actor.getId(),
                previous.get("payment_date"), previous.get("amortization_percent"),
                previous.get("interest_reincorporated"), request.paymentDate(), request.amortizationPercent(),
                request.interestReincorporated());
        return jdbc.queryForObject("""
                SELECT id, code, maturity_date, coupon_number, payment_date,
                       amortization_percent, interest_reincorporated
                FROM public.bond_coupon_schedule WHERE id = ?
                """, (rs, row) -> mapCoupon(rs), couponId);
    }

    @Transactional(readOnly = true)
    public List<BondCouponAuditResponse> couponAudit(
            String code, LocalDate maturityDate, UUID couponId, User owner) {
        if (owner == null || owner.getId() == null) throw new IllegalArgumentException("Authenticated user is required");
        return jdbc.query("""
                SELECT id, coupon_id, action, changed_by_user_id, previous_values::text, new_values::text, changed_at
                FROM public.bond_coupon_schedule_audit_logs
                WHERE code = ? AND maturity_date = ? AND coupon_id = ?
                ORDER BY changed_at, id
                """, (rs, row) -> new BondCouponAuditResponse(
                rs.getObject("id", UUID.class), rs.getObject("coupon_id", UUID.class),
                rs.getString("action"), rs.getObject("changed_by_user_id", UUID.class), rs.getString("previous_values"),
                rs.getString("new_values"), rs.getTimestamp("changed_at").toInstant()),
                code, maturityDate, couponId);
    }

    private void applyIssuer(UUID issuerId, UUID instrumentId) {
        if (issuerId == null) {
            jdbc.update("UPDATE public.investment_instruments SET issuer_id = NULL WHERE id = ?", instrumentId);
            return;
        }
        String issuerName = jdbc.queryForObject(
                "SELECT name FROM public.issuers WHERE id = ?", String.class, issuerId);
        jdbc.update("UPDATE public.investment_instruments SET issuer_id = ?, issuer = ? WHERE id = ?",
                issuerId, issuerName, instrumentId);
    }

    private List<BondCouponInput> generateDefaultSchedule(CreateBondRequest request) {
        return BondPaymentScheduleGenerator.generate(
                request.issueDate(), request.accrualStartDate(), request.maturityDate(),
                request.couponPaymentsPerYear(), request.amortizationType(), request.amortizationBasis());
    }

    static List<BondCouponInput> normalizeSchedule(
            List<BondCouponInput> coupons, LocalDate maturity, String amortizationBasis) {
        if (coupons == null || coupons.isEmpty()) return List.of();
        String basis = BondPaymentScheduleGenerator.normalizeBasis(amortizationBasis);
        List<BondCouponInput> normalized = new ArrayList<>(coupons.size());
        BigDecimal allocated = BigDecimal.ZERO;
        for (int i = 0; i < coupons.size(); i++) {
            BondCouponInput coupon = coupons.get(i);
            if (coupon == null || coupon.paymentDate() == null) {
                throw new IllegalArgumentException("Every payment must have a date");
            }
            boolean finalPayment = i == coupons.size() - 1;
            BigDecimal percent = coupon.amortizationPercent();
            if (finalPayment && "COUPON_DATE_VALUE".equals(basis)) {
                percent = new BigDecimal("100.000000");
            } else if (percent == null) {
                percent = finalPayment && "ISSUE_VALUE".equals(basis)
                        ? new BigDecimal("100.000000").subtract(allocated)
                        : BigDecimal.ZERO.setScale(6);
            }
            if (percent.signum() < 0 || percent.compareTo(new BigDecimal("100")) > 0) {
                throw new IllegalArgumentException("Amortization percentage must be between 0 and 100");
            }
            if ("ISSUE_VALUE".equals(basis)) allocated = allocated.add(percent);
            normalized.add(new BondCouponInput(coupon.paymentDate(), percent, coupon.interestReincorporated()));
        }
        if ("ISSUE_VALUE".equals(basis) && allocated.compareTo(new BigDecimal("100")) > 0) {
            throw new IllegalArgumentException("Total amortization based on issue value cannot exceed 100%");
        }
        if (!normalized.get(normalized.size() - 1).paymentDate().equals(maturity)) {
            throw new IllegalArgumentException("The final payment must occur on the bond maturity date");
        }
        return List.copyOf(normalized);
    }

    private void validateSchedule(
            List<BondCouponInput> coupons, LocalDate start, LocalDate maturity, String amortizationBasis) {
        Set<LocalDate> dates = new HashSet<>();
        LocalDate previous = start;
        String basis = BondPaymentScheduleGenerator.normalizeBasis(amortizationBasis);
        BigDecimal totalAmortization = BigDecimal.ZERO;
        for (BondCouponInput coupon : coupons) {
            if (coupon.paymentDate() == null || coupon.paymentDate().isAfter(maturity)
                    || (start != null && !coupon.paymentDate().isAfter(start))) {
                throw new IllegalArgumentException("Payment dates must be after the start date and on or before maturity");
            }
            if (!dates.add(coupon.paymentDate()) || (previous != null && coupon.paymentDate().isBefore(previous))) {
                throw new IllegalArgumentException("Payment dates must be unique and ordered");
            }
            if (coupon.amortizationPercent() == null || coupon.amortizationPercent().signum() < 0
                    || coupon.amortizationPercent().compareTo(new BigDecimal("100")) > 0) {
                throw new IllegalArgumentException("Amortization percentage must be between 0 and 100");
            }
            if ("ISSUE_VALUE".equals(basis)) totalAmortization = totalAmortization.add(coupon.amortizationPercent());
            previous = coupon.paymentDate();
        }
        if ("ISSUE_VALUE".equals(basis) && totalAmortization.compareTo(new BigDecimal("100")) > 0) {
            throw new IllegalArgumentException("Total amortization based on issue value cannot exceed 100%");
        }
        if (!coupons.isEmpty() && !coupons.get(coupons.size() - 1).paymentDate().equals(maturity)) {
            throw new IllegalArgumentException("The final payment must occur on the bond maturity date");
        }
        if ("COUPON_DATE_VALUE".equals(basis) && !coupons.isEmpty()
                && coupons.get(coupons.size() - 1).amortizationPercent().compareTo(new BigDecimal("100")) != 0) {
            throw new IllegalArgumentException("The maturity payment must amortize 100% of the outstanding principal");
        }
    }

    private UUID insertCoupon(String code, LocalDate maturity, int number, BondCouponInput coupon) {
        UUID id = UuidCreator.getTimeOrderedEpoch();
        jdbc.update("""
                INSERT INTO public.bond_coupon_schedule
                    (id, code, maturity_date, coupon_number, payment_date, amortization_percent,
                     interest_reincorporated)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                """, id, code, maturity, number, coupon.paymentDate(),
                coupon.amortizationPercent() == null ? BigDecimal.ZERO : coupon.amortizationPercent(), coupon.interestReincorporated());
        return id;
    }

    private void recordCouponCreated(
            String code, LocalDate maturity, UUID couponId, User actor, BondCouponInput coupon) {
        jdbc.update("""
                INSERT INTO public.bond_coupon_schedule_audit_logs
                    (id, code, maturity_date, coupon_id, action, changed_by_user_id, previous_values, new_values)
                VALUES (?, ?, ?, ?, 'CREATED', ?, '{}'::jsonb, jsonb_build_object(
                    'paymentDate', ?, 'amortizationPercent', ?, 'interestReincorporated', ?))
                """, UuidCreator.getTimeOrderedEpoch(), code, maturity, couponId, actor.getId(),
                coupon.paymentDate(), coupon.amortizationPercent() == null ? BigDecimal.ZERO : coupon.amortizationPercent(), coupon.interestReincorporated());
    }

    private String normalizeCountry(String value) {
        String country = value == null || value.isBlank() ? "BR" : value.trim().toUpperCase();
        if (!country.matches("[A-Z]{2}")) {
            throw new IllegalArgumentException("Bond issuer country must be an ISO 3166-1 alpha-2 code");
        }
        return country;
    }

    private String normalizeChoice(String value, String fallback, Set<String> allowed, String label) {
        String normalized = value == null || value.isBlank() ? fallback : value.trim().toUpperCase();
        if (!allowed.contains(normalized)) throw new IllegalArgumentException("Unsupported " + label);
        return normalized;
    }

    private void requireActor(User actor) {
        if (actor == null || actor.getId() == null) {
            throw new IllegalArgumentException("Authenticated user is required");
        }
    }

    private BondCouponResponse mapCoupon(ResultSet rs) throws SQLException {
        return new BondCouponResponse(rs.getObject("id", UUID.class), rs.getString("code"),
                rs.getObject("maturity_date", LocalDate.class), rs.getInt("coupon_number"),
                rs.getObject("payment_date", LocalDate.class), rs.getBigDecimal("amortization_percent"), rs.getBoolean("interest_reincorporated"));
    }

    private record BondRow(UUID instrumentId, String indexer, BigDecimal contractedRate,
            String contractedRateUnit, LocalDate issueDate, LocalDate accrualStartDate,
            LocalDate maturityDate, Integer couponPaymentsPerYear, BigDecimal preFixedRatePercent,
            String yieldDayBasis, String yieldRateConvention, String dayCountConvention, String amortizationType, String amortizationBasis,
            String businessDayConvention, String issuerCountryCode, String bondCategory,
            String brazilianTaxIncentive) {}
}
