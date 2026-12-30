package com.bracco.ledgerflow.investment;

import com.bracco.ledgerflow.investment.dto.UpdateInvestmentLotTermsRequest;
import com.bracco.ledgerflow.instrument.AssetClass;
import com.bracco.ledgerflow.user.User;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class InvestmentLotTermsService {
    private static final Set<String> RATE_UNITS = Set.of(
            "PERCENTAGE_POINTS_PER_YEAR", "PERCENTAGE_OF_INDEX");
    private static final Set<String> DAY_COUNT_CONVENTIONS = Set.of(
            "ACT_365", "ACT_360", "BUSINESS_252", "THIRTY_360");
    private static final Set<String> AMORTIZATION_TYPES = Set.of(
            "BULLET", "PERIODIC_INTEREST", "PRICE", "SAC", "CUSTOM");

    private final InvestmentLotRepository lotRepository;
    private final JdbcTemplate jdbcTemplate;
    private final ObjectMapper objectMapper;

    public InvestmentLotTermsService(
            InvestmentLotRepository lotRepository,
            JdbcTemplate jdbcTemplate,
            ObjectMapper objectMapper) {
        this.lotRepository = lotRepository;
        this.jdbcTemplate = jdbcTemplate;
        this.objectMapper = objectMapper;
    }

    @Transactional
    public InvestmentLot update(
            UUID portfolioId,
            UUID lotId,
            User owner,
            UpdateInvestmentLotTermsRequest request) {
        if (owner == null || owner.getId() == null) {
            throw new IllegalArgumentException("Authenticated lot owner is required");
        }
        if (request == null) {
            throw new IllegalArgumentException("Investment lot terms are required");
        }

        InvestmentLot lot = lotRepository.findByIdAndPortfolioIdAndOwnerIdForUpdate(
                        lotId, portfolioId, owner.getId())
                .orElseThrow(() -> new InvestmentLotNotFoundException(lotId));
        if (lot.getInstrument().getAssetClass() != AssetClass.FIXED_INCOME) {
            throw new IllegalArgumentException("Contract terms can only be edited for fixed-income assets");
        }

        String indexer = normalizeIndexer(request.indexer());
        BigDecimal rate = normalizeRate(request.contractedRate());
        String rateUnit = normalizeChoice(request.contractedRateUnit(), RATE_UNITS, "Contracted rate unit");
        String dayCount = normalizeChoice(request.dayCountConvention(),
                DAY_COUNT_CONVENTIONS, "Day-count convention");
        String amortization = normalizeChoice(request.amortizationType(),
                AMORTIZATION_TYPES, "Amortization type");
        String yieldDayBasis = normalizeChoice(request.yieldDayBasis(),
                Set.of("BUSINESS_DAYS", "CALENDAR_DAYS"), "Yield day basis");
        String yieldRateConvention = normalizeChoice(request.yieldRateConvention(),
                Set.of("EXPONENTIAL", "LINEAR"), "Yield rate convention");
        BigDecimal preFixedRate = normalizeRate(request.preFixedRatePercent());

        if ((rate == null) != (rateUnit == null)) {
            throw new IllegalArgumentException(
                    "Contracted rate and contracted rate unit must be provided together");
        }
        FixedIncomeContractTerms validatedTerms = new FixedIncomeContractTerms(
                indexer, rate, rateUnit == null ? null : ContractedRateUnit.valueOf(rateUnit),
                request.issueDate(), request.accrualStartDate(), request.maturityDate(),
                request.couponPaymentsPerYear(), preFixedRate, yieldDayBasis, yieldRateConvention,
                dayCount, amortization);
        validatedTerms.validate(lot.getAcquisitionDate());

        Map<String, Object> before = snapshot(lot);
        lot.updateContractTerms(indexer, rate, rateUnit,
                request.issueDate(), request.accrualStartDate(), request.maturityDate(),
                request.couponPaymentsPerYear(), preFixedRate, yieldDayBasis, yieldRateConvention,
                dayCount, amortization);
        lotRepository.saveAndFlush(lot);
        Map<String, Object> after = snapshot(lot);

        jdbcTemplate.update("""
                INSERT INTO public.investment_lot_terms_audit_logs
                    (investment_lot_id, changed_by_user_id, previous_terms, new_terms)
                VALUES (?, ?, ?::jsonb, ?::jsonb)
                """,
                lot.getId(), owner.getId(), toJson(before), toJson(after));
        return lot;
    }

    private String normalizeIndexer(String value) {
        if (value == null || value.isBlank()) return null;
        String normalized = value.trim().toUpperCase(Locale.ROOT);
        if (!normalized.matches("[A-Z0-9_+.-]{1,30}")) {
            throw new IllegalArgumentException("Indexer must contain only letters, numbers, _, +, . or -");
        }
        return normalized;
    }

    private BigDecimal normalizeRate(BigDecimal value) {
        if (value == null) return null;
        if (value.signum() < 0) {
            throw new IllegalArgumentException("Contracted rate cannot be negative");
        }
        try {
            return value.setScale(10, RoundingMode.UNNECESSARY);
        } catch (ArithmeticException exception) {
            throw new IllegalArgumentException("Contracted rate cannot have more than 10 decimal places");
        }
    }

    private String normalizeChoice(String value, Set<String> allowed, String field) {
        if (value == null || value.isBlank()) return null;
        String normalized = value.trim().toUpperCase(Locale.ROOT);
        if (!allowed.contains(normalized)) {
            throw new IllegalArgumentException(field + " is not supported: " + normalized);
        }
        return normalized;
    }

    private Map<String, Object> snapshot(InvestmentLot lot) {
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("indexer", lot.getIndexer());
        values.put("contractedRate", lot.getContractedRate());
        values.put("contractedRateUnit", lot.getContractedRateUnit());
        values.put("issueDate", lot.getIssueDate());
        values.put("accrualStartDate", lot.getAccrualStartDate());
        values.put("maturityDate", lot.getMaturityDate());
        values.put("couponPaymentsPerYear", lot.getCouponPaymentsPerYear());
        values.put("preFixedRatePercent", lot.getPreFixedRatePercent());
        values.put("yieldDayBasis", lot.getYieldDayBasis());
        values.put("yieldRateConvention", lot.getYieldRateConvention());
        values.put("dayCountConvention", lot.getDayCountConvention());
        values.put("amortizationType", lot.getAmortizationType());
        return values;
    }

    private String toJson(Map<String, Object> value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JacksonException exception) {
            throw new IllegalStateException("Unable to serialize investment lot term audit", exception);
        }
    }
}
