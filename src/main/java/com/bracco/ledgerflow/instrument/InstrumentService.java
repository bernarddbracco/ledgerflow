package com.bracco.ledgerflow.instrument;

import com.bracco.ledgerflow.investment.InvestmentTransactionRepository;
import com.bracco.ledgerflow.investment.InvestmentLotRepository;
import com.bracco.ledgerflow.investment.InvestmentTransactionSide;
import com.bracco.ledgerflow.investment.InvestmentTransactionStatus;
import com.bracco.ledgerflow.portfolio.PortfolioPositionRepository;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Currency;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class InstrumentService {

    private final InvestmentInstrumentRepository repository;
    private final InstrumentPriceRepository priceRepository;
    private final InvestmentTransactionRepository transactionRepository;
    private final InstrumentIdentifierRepository identifiers;
    private final PortfolioPositionRepository positions;
    private final InvestmentLotRepository lots;

    public InstrumentService(
            InvestmentInstrumentRepository repository,
            InstrumentPriceRepository priceRepository,
            InvestmentTransactionRepository transactionRepository,
            InstrumentIdentifierRepository identifiers,
            PortfolioPositionRepository positions,
            InvestmentLotRepository lots) {
        this.repository = repository;
        this.priceRepository = priceRepository;
        this.transactionRepository = transactionRepository;
        this.identifiers = identifiers;
        this.positions = positions;
        this.lots = lots;
    }

    @Transactional
    public InvestmentInstrument create(
            String code,
            String name,
            AssetClass assetClass,
            String currency,
            String isin,
            String issuer,
            String exchange,
            java.time.LocalDate maturityDate) {
        return create(code, name, assetClass, currency, isin, issuer, exchange, maturityDate, null, null);
    }

    @Transactional
    public InvestmentInstrument create(
            String code,
            String name,
            AssetClass assetClass,
            String currency,
            String isin,
            String issuer,
            String exchange,
            java.time.LocalDate maturityDate,
            BigDecimal futuresPointValue,
            FundType fundType) {
        boolean hasCode = code != null && !code.isBlank();
        if (!hasCode && isin != null && !isin.isBlank()) code = "ISIN-" + isin.trim();
        InstrumentData data = normalize(code, name, assetClass, currency, isin, issuer, exchange, maturityDate, futuresPointValue, fundType);
        if (data.assetClass() == AssetClass.FIXED_INCOME && data.maturityDate() == null) {
            throw new IllegalArgumentException("Fixed-income bonds require a maturity date");
        }
        var byCode = data.assetClass() == AssetClass.FIXED_INCOME
                ? repository.findByNormalizedCodeAndMaturityDate(data.normalizedCode(), data.maturityDate())
                : findIdentity(InstrumentIdentifier.Kind.CODE, data.normalizedCode());
        var byIsin = data.isin() == null ? java.util.Optional.<InvestmentInstrument>empty()
                : findIdentity(InstrumentIdentifier.Kind.ISIN, data.isin());
        if (byCode.isPresent() && byIsin.isPresent()
                && !byCode.get().getId().equals(byIsin.get().getId())) {
            throw new InstrumentAlreadyExistsException(data.code());
        }
        var matched = byCode.isPresent() ? byCode : byIsin;
        if (matched.isPresent()) {
            var instrument = matched.get();
            checkIsinCompatible(instrument, data.isin());
            if (instrument.getAssetClass() == AssetClass.FIXED_INCOME
                    && (!java.util.Objects.equals(instrument.getMaturityDate(), data.maturityDate())
                    || !instrument.getNormalizedCode().equals(data.normalizedCode()))) {
                throw new InstrumentAlreadyExistsException(data.code());
            }
            if (hasCode && data.assetClass() != AssetClass.FIXED_INCOME) {
                registerIdentifier(instrument.getId(), InstrumentIdentifier.Kind.CODE, data.normalizedCode());
            }
            if (data.isin() != null) registerIdentifier(instrument.getId(), InstrumentIdentifier.Kind.ISIN, data.isin());
            return instrument;
        }
        try {
            var instrument = repository.saveAndFlush(new InvestmentInstrument(
                    data.code(), data.normalizedCode(), data.name(), data.assetClass(),
                    data.currency(), data.isin(), data.issuer(), data.exchange(), data.maturityDate(),
                    data.futuresPointValue(), data.fundType()));
            if (data.assetClass() != AssetClass.FIXED_INCOME) {
                registerIdentifier(instrument.getId(), InstrumentIdentifier.Kind.CODE, data.normalizedCode());
            }
            if (data.isin() != null) registerIdentifier(instrument.getId(), InstrumentIdentifier.Kind.ISIN, data.isin());
            return instrument;
        } catch (DataIntegrityViolationException exception) {
            throw translateConstraint(exception, data.code(), data.isin());
        }
    }

    @Transactional
    public InvestmentInstrument registerCvmFund(String cnpj, String name) {
        String normalizedCnpj = cnpj == null ? "" : cnpj.replaceAll("\\D", "");
        if (!normalizedCnpj.matches("[0-9]{14}")) {
            throw new IllegalArgumentException("A valid 14-digit CNPJ is required for CVM fund onboarding");
        }
        if (name == null || name.isBlank() || name.trim().length() > 150) {
            throw new IllegalArgumentException("The CVM fund name must contain between 1 and 150 characters");
        }
        var existing = repository.findAllByCvmCnpj(normalizedCnpj);
        if (existing.size() == 1) return existing.getFirst();
        if (existing.size() > 1) {
            throw new IllegalStateException("CNPJ is shared by multiple CVM registrations; use the official CVM registration ID");
        }

        String code = "CVM-" + normalizedCnpj;
        // CVM catalogue search does not yet provide a normalized economic fund type.
        // Keep the required classification explicit as OTHER rather than guessing.
        InvestmentInstrument instrument = create(code, name.trim(), AssetClass.INVESTMENT_FUND,
                "BRL", null, null, "CVM", null, null, FundType.OTHER);
        instrument.assignCvmCnpj(normalizedCnpj);
        try {
            return repository.saveAndFlush(instrument);
        } catch (DataIntegrityViolationException exception) {
            var concurrent = repository.findAllByCvmCnpj(normalizedCnpj);
            if (concurrent.size() == 1) return concurrent.getFirst();
            throw exception;
        }
    }

    @Transactional(readOnly = true)
    public List<InvestmentInstrument> search(String query, AssetClass assetClass, InstrumentStatus status) {
        String normalizedSearch = query == null || query.isBlank() ? null : query.trim();
        InstrumentStatus effectiveStatus = status == null ? InstrumentStatus.ACTIVE : status;
        if (normalizedSearch == null) {
            return assetClass == null
                    ? repository.findAllByStatusOrderByNameAsc(effectiveStatus)
                    : repository.findAllByStatusAndAssetClassOrderByNameAsc(effectiveStatus, assetClass);
        }
        return repository.search(effectiveStatus, assetClass, normalizedSearch);
    }

    @Transactional(readOnly = true)
    public InvestmentInstrument getById(UUID id) {
        return repository.findById(id).orElseThrow(() -> new InstrumentNotFoundException(id));
    }

    @Transactional(readOnly = true)
    public boolean isEditableByUser(UUID instrumentId, UUID userId) {
        return positions.countDistinctOwnersOtherThan(instrumentId, userId) == 0
                && transactionRepository.countDistinctOwnersOtherThanInstrument(instrumentId, userId) == 0
                && lots.countDistinctOwnersOtherThanInstrument(instrumentId, userId) == 0;
    }

    @Transactional(readOnly = true)
    public java.util.Set<UUID> findSharedInstrumentIds(java.util.Collection<UUID> instrumentIds, UUID userId) {
        if (instrumentIds.isEmpty()) return java.util.Set.of();
        java.util.Set<UUID> shared = new java.util.HashSet<>(positions.findInstrumentIdsUsedByOtherOwners(instrumentIds, userId));
        shared.addAll(transactionRepository.findInstrumentIdsUsedByOtherOwners(instrumentIds, userId));
        shared.addAll(lots.findInstrumentIdsUsedByOtherOwners(instrumentIds, userId));
        return java.util.Set.copyOf(shared);
    }

    @Transactional
    public InvestmentInstrument updateForUser(
            UUID id,
            String code,
            String name,
            AssetClass assetClass,
            String currency,
            String isin,
            String issuer,
            String exchange,
            java.time.LocalDate maturityDate,
            BigDecimal futuresPointValue,
            FundType fundType,
            UUID userId) {
        repository.findByIdForUpdate(id).orElseThrow(() -> new InstrumentNotFoundException(id));
        if (!isEditableByUser(id, userId)) {
            throw new InstrumentSharedException();
        }
        return update(id, code, name, assetClass, currency, isin, issuer, exchange,
                maturityDate, futuresPointValue, fundType);
    }

    @Transactional
    public InvestmentInstrument update(
            UUID id,
            String code,
            String name,
            AssetClass assetClass,
            String currency,
            String isin,
            String issuer,
            String exchange,
            java.time.LocalDate maturityDate) {
        return update(id, code, name, assetClass, currency, isin, issuer, exchange, maturityDate, null, null);
    }

    @Transactional
    public InvestmentInstrument update(
            UUID id,
            String code,
            String name,
            AssetClass assetClass,
            String currency,
            String isin,
            String issuer,
            String exchange,
            java.time.LocalDate maturityDate,
            BigDecimal futuresPointValue,
            FundType fundType) {
        InvestmentInstrument instrument = repository.findByIdForUpdate(id)
                .orElseThrow(() -> new InstrumentNotFoundException(id));
        InstrumentData data = normalize(code, name, assetClass, currency, isin, issuer, exchange, maturityDate, futuresPointValue, fundType);
        boolean completingLegacyBond = instrument.getAssetClass() == AssetClass.FIXED_INCOME
                && instrument.getMaturityDate() == null && data.maturityDate() != null
                && data.assetClass() == AssetClass.FIXED_INCOME;
        if (instrument.getAssetClass() == AssetClass.FIXED_INCOME
                && (data.assetClass() != AssetClass.FIXED_INCOME
                || (!java.util.Objects.equals(instrument.getMaturityDate(), data.maturityDate())
                && !completingLegacyBond))) {
            throw new IllegalArgumentException("Bond maturity date is part of its identity and cannot be changed");
        }
        if (data.assetClass() == AssetClass.FIXED_INCOME && data.maturityDate() == null) {
            throw new IllegalArgumentException("Fixed-income bonds require a maturity date");
        }
        if (!instrument.getCurrency().equals(data.currency())
                && (priceRepository.existsByInstrumentId(id) || transactionRepository.existsByInstrumentId(id))) {
            throw new IllegalArgumentException(
                    "Instrument currency cannot be changed after price or transaction history exists");
        }
        ensureUnique(data, id);
        checkIsinCompatible(instrument, data.isin());
        if (data.assetClass() != AssetClass.FIXED_INCOME) {
            var codeIdentity = findIdentity(InstrumentIdentifier.Kind.CODE, data.normalizedCode());
            if (codeIdentity.isPresent() && !codeIdentity.get().getId().equals(id)) {
                throw new InstrumentAlreadyExistsException(data.code());
            }
        }
        if (data.isin() != null) {
            var isinIdentity = findIdentity(InstrumentIdentifier.Kind.ISIN, data.isin());
            if (isinIdentity.isPresent() && !isinIdentity.get().getId().equals(id)) {
                throw new InstrumentAlreadyExistsException(data.isin());
            }
        }
        try {
            instrument.updateDetails(
                    data.code(), data.normalizedCode(), data.name(), data.assetClass(),
                    data.currency(), data.isin(), data.issuer(), data.exchange(), data.maturityDate(),
                    data.futuresPointValue(), data.fundType());
            var saved = repository.saveAndFlush(instrument);
            if (data.assetClass() != AssetClass.FIXED_INCOME) {
                registerIdentifier(id, InstrumentIdentifier.Kind.CODE, data.normalizedCode());
            }
            if (data.isin() != null) registerIdentifier(id, InstrumentIdentifier.Kind.ISIN, data.isin());
            return saved;
        } catch (DataIntegrityViolationException exception) {
            throw translateConstraint(exception, data.code(), data.isin());
        }
    }

    @Transactional
    public InvestmentInstrument updateFundDomicile(UUID id, FundDomicile domicile, UUID userId) {
        InvestmentInstrument instrument = repository.findByIdForUpdate(id)
                .orElseThrow(() -> new InstrumentNotFoundException(id));
        boolean fund = instrument.getAssetClass() == AssetClass.INVESTMENT_FUND
                || instrument.getAssetClass() == AssetClass.ETF
                || instrument.getAssetClass() == AssetClass.REAL_ESTATE_FUND;
        if (!fund) {
            if (domicile != null) throw new IllegalArgumentException("Fund domicile only applies to fund instruments");
            return instrument;
        }
        // Null means an older API client omitted this optional field: preserve existing classification.
        if (domicile == null || domicile == instrument.getFundDomicile()) return instrument;
        if (!isEditableByUser(id, userId)) throw new InstrumentSharedException();
        instrument.assignFundDomicile(domicile);
        return repository.saveAndFlush(instrument);
    }

    @Transactional
    public InvestmentInstrument deactivate(UUID id) {
        InvestmentInstrument instrument = repository.findByIdForUpdate(id)
                .orElseThrow(() -> new InstrumentNotFoundException(id));
        // Include confirmed trades that have not yet reached the position projection.
        if (positions.countOpenPositions(id) > 0 || hasUnsettledPosition(id)) {
            throw new InstrumentHasPositionsException();
        }
        instrument.deactivate();
        return instrument;
    }

    private boolean hasUnsettledPosition(UUID instrumentId) {
        for (UUID portfolioId : transactionRepository.findPortfoliosForInstrument(
                instrumentId, InvestmentTransactionStatus.CONFIRMED)) {
            var baseline = lots.findLegacyOpeningBaselineAt(portfolioId, instrumentId);
            var trades = baseline == null
                    ? transactionRepository.calculateNetQuantity(portfolioId, instrumentId,
                            InvestmentTransactionStatus.CONFIRMED, InvestmentTransactionSide.BUY)
                    : transactionRepository.calculateNetQuantityAfter(portfolioId, instrumentId,
                            InvestmentTransactionStatus.CONFIRMED, InvestmentTransactionSide.BUY, baseline);
            var opening = lots.sumLegacyOpeningQuantity(portfolioId, instrumentId);
            if ((trades == null ? BigDecimal.ZERO : trades)
                    .add(opening == null ? BigDecimal.ZERO : opening).signum() != 0) {
                return true;
            }
        }
        return false;
    }

    @Transactional
    public InvestmentInstrument activate(UUID id) {
        InvestmentInstrument instrument = repository.findByIdForUpdate(id)
                .orElseThrow(() -> new InstrumentNotFoundException(id));
        instrument.activate();
        return instrument;
    }

    private InstrumentData normalize(
            String code,
            String name,
            AssetClass assetClass,
            String currency,
            String isin,
            String issuer,
            String exchange,
            java.time.LocalDate maturityDate,
            BigDecimal futuresPointValue,
            FundType fundType) {
        if (code == null || code.isBlank() || code.trim().length() > 40) {
            throw new IllegalArgumentException("Instrument code is required and must not exceed 40 characters");
        }
        if (name == null || name.isBlank() || name.trim().length() > 150) {
            throw new IllegalArgumentException("Instrument name is required and must not exceed 150 characters");
        }
        if (assetClass == null) {
            throw new IllegalArgumentException("Instrument asset class is required");
        }

        boolean futures = assetClass == AssetClass.FUTURES;
        if (futures) {
            if (futuresPointValue == null || futuresPointValue.signum() <= 0) {
                throw new IllegalArgumentException("Futures point value must be greater than zero");
            }
            try {
                futuresPointValue = futuresPointValue.setScale(8, RoundingMode.UNNECESSARY);
            } catch (ArithmeticException exception) {
                throw new IllegalArgumentException("Futures point value cannot have more than 8 decimal places");
            }
        } else if (futuresPointValue != null) {
            throw new IllegalArgumentException("Futures point value only applies to futures instruments");
        }

        boolean fund = assetClass == AssetClass.INVESTMENT_FUND
                || assetClass == AssetClass.ETF || assetClass == AssetClass.REAL_ESTATE_FUND;
        if (fund && fundType == null) {
            throw new IllegalArgumentException("Fund type is required for fund instruments");
        }
        if (!fund && fundType != null) {
            throw new IllegalArgumentException("Fund type only applies to fund instruments");
        }

        String normalizedCode = code.trim().toUpperCase(Locale.ROOT);
        if (!normalizedCode.matches("[A-Z0-9][A-Z0-9._+-]{0,39}")) {
            throw new IllegalArgumentException("Instrument code contains unsupported characters");
        }
        String normalizedCurrency = currency == null || currency.isBlank()
                ? "BRL" : currency.trim().toUpperCase(Locale.ROOT);
        try {
            Currency.getInstance(normalizedCurrency);
        } catch (IllegalArgumentException exception) {
            throw new IllegalArgumentException("Unsupported ISO 4217 currency: " + normalizedCurrency);
        }

        String normalizedIsin = isin == null || isin.isBlank()
                ? null : isin.trim().toUpperCase(Locale.ROOT);
        if (normalizedIsin != null && !normalizedIsin.matches("[A-Z0-9]{12}")) {
            throw new IllegalArgumentException("ISIN must contain 12 alphanumeric characters");
        }

        return new InstrumentData(
                normalizedCode,
                normalizedCode.toLowerCase(Locale.ROOT),
                name.trim(),
                assetClass,
                normalizedCurrency,
                normalizedIsin,
                normalizeOptional(issuer, 150, "Issuer"),
                normalizeOptional(exchange, 30, "Exchange"),
                maturityDate,
                futuresPointValue,
                fundType
        );
    }

    private void ensureUnique(InstrumentData data, UUID currentId) {
        java.util.Optional<InvestmentInstrument> existingCode = data.assetClass() == AssetClass.FIXED_INCOME
                ? repository.findByNormalizedCodeAndMaturityDate(data.normalizedCode(), data.maturityDate())
                : repository.findByNormalizedCodeAndAssetClassNot(data.normalizedCode(), AssetClass.FIXED_INCOME);
        existingCode.ifPresent(existing -> {
            if (!existing.getId().equals(currentId)) {
                throw new InstrumentAlreadyExistsException(data.code());
            }
        });
        if (data.isin() != null && repository.existsByIsin(data.isin())) {
            boolean sameInstrument = currentId != null
                    && repository.findById(currentId).map(existing -> data.isin().equals(existing.getIsin())).orElse(false);
            if (!sameInstrument) {
                throw new InstrumentAlreadyExistsException(data.isin());
            }
        }
    }

    private java.util.Optional<InvestmentInstrument> findIdentity(InstrumentIdentifier.Kind kind, String value) {
        var identifier = identifiers.findByKindAndNormalizedValue(kind, value);
        if (identifier.isPresent()) return repository.findById(identifier.get().getInstrumentId());
        return switch (kind) {
            case CODE -> repository.findByNormalizedCodeAndAssetClassNot(value, AssetClass.FIXED_INCOME);
            case ISIN -> repository.findByIsin(value);
            case SELIC_CODE, MARKET_DATA, CVM_FUND_REGISTRATION, CVM_CLASS_REGISTRATION, CVM_SUBCLASS -> java.util.Optional.empty();
        };
    }

    private void checkIsinCompatible(InvestmentInstrument instrument, String isin) {
        if (isin == null) return;
        String known = identifiers.findByInstrumentIdAndKind(instrument.getId(), InstrumentIdentifier.Kind.ISIN)
                .map(InstrumentIdentifier::getNormalizedValue).orElse(instrument.getIsin());
        if (known != null && !known.equalsIgnoreCase(isin)) {
            throw new InstrumentAlreadyExistsException(instrument.getCode());
        }
    }

    @Transactional
    public void registerOfficialIdentifier(UUID instrumentId, InstrumentIdentifier.Kind kind, String value) {
        if (kind == InstrumentIdentifier.Kind.CODE) {
            throw new IllegalArgumentException("Use the instrument code field for CODE identifiers");
        }
        getById(instrumentId);
        registerIdentifier(instrumentId, kind, value == null ? null : value.trim().toUpperCase(Locale.ROOT));
    }

    private void registerIdentifier(UUID id, InstrumentIdentifier.Kind kind, String value) {
        var existing = identifiers.findByKindAndNormalizedValue(kind, value);
        if (existing.isPresent()) {
            if (!existing.get().getInstrumentId().equals(id)) throw new InstrumentAlreadyExistsException(value);
            return;
        }
        identifiers.saveAndFlush(new InstrumentIdentifier(id, kind, value));
    }

    private String normalizeOptional(String value, int maxLength, String field) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String normalized = value.trim();
        if (normalized.length() > maxLength) {
            throw new IllegalArgumentException(field + " cannot exceed " + maxLength + " characters");
        }
        return normalized;
    }

    private RuntimeException translateConstraint(
            DataIntegrityViolationException exception,
            String code,
            String isin) {
        String message = exception.getMostSpecificCause() == null
                ? exception.getMessage() : exception.getMostSpecificCause().getMessage();
        if (message != null && message.contains("uk_instruments_isin")) {
            return new InstrumentAlreadyExistsException(isin);
        }
        if (message != null && (message.contains("uk_instruments_non_fixed_income_code") || message.contains("uk_instruments_fixed_income_code_maturity"))) {
            return new InstrumentAlreadyExistsException(code);
        }
        return exception;
    }

    private record InstrumentData(
            String code,
            String normalizedCode,
            String name,
            AssetClass assetClass,
            String currency,
            String isin,
            String issuer,
            String exchange,
            java.time.LocalDate maturityDate,
            BigDecimal futuresPointValue,
            FundType fundType) {
    }
}
