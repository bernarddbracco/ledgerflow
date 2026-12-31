package com.bracco.ledgerflow.investment;

import com.bracco.ledgerflow.account.Account;
import com.bracco.ledgerflow.account.AccountNotFoundException;
import com.bracco.ledgerflow.account.AccountRepository;
import com.bracco.ledgerflow.instrument.InstrumentNotFoundException;
import com.bracco.ledgerflow.instrument.InstrumentStatus;
import com.bracco.ledgerflow.instrument.InvestmentInstrument;
import com.bracco.ledgerflow.instrument.InvestmentInstrumentRepository;
import com.bracco.ledgerflow.outbox.OutboxEventService;
import com.bracco.ledgerflow.portfolio.Portfolio;
import com.bracco.ledgerflow.portfolio.PortfolioArchivedException;
import com.bracco.ledgerflow.portfolio.PortfolioNotFoundException;
import com.bracco.ledgerflow.portfolio.PortfolioRepository;
import com.bracco.ledgerflow.user.User;
import com.bracco.ledgerflow.user.UserRepository;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDate;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.bracco.ledgerflow.transfer.IdempotencyConflictException;

@Service
public class InvestmentTransactionService {

    private static final int DECIMAL_SCALE = 8;
    private final UserRepository userRepository;
    private final AccountRepository accountRepository;
    private final PortfolioRepository portfolioRepository;
    private final InvestmentInstrumentRepository instrumentRepository;
    private final InvestmentTransactionRepository transactionRepository;
    private final InvestmentLotRepository lotRepository;
    private final OutboxEventService outboxEventService;
    private final InvestmentTransactionCorrectionService correctionService;

    public InvestmentTransactionService(
            UserRepository userRepository,
            AccountRepository accountRepository,
            PortfolioRepository portfolioRepository,
            InvestmentInstrumentRepository instrumentRepository,
            InvestmentTransactionRepository transactionRepository,
            InvestmentLotRepository lotRepository,
            OutboxEventService outboxEventService,
            InvestmentTransactionCorrectionService correctionService) {
        this.userRepository = userRepository;
        this.accountRepository = accountRepository;
        this.portfolioRepository = portfolioRepository;
        this.instrumentRepository = instrumentRepository;
        this.transactionRepository = transactionRepository;
        this.lotRepository = lotRepository;
        this.outboxEventService = outboxEventService;
        this.correctionService = correctionService;
    }

    @Transactional
    public InvestmentTransactionResult create(
            UUID portfolioId,
            UUID instrumentId,
            InvestmentTransactionSide side,
            BigDecimal quantity,
            BigDecimal unitPrice,
            BigDecimal fees,
            LocalDate tradeDate,
            LocalDate settlementDate,
            User owner,
            String idempotencyKey) {
        return create(portfolioId, instrumentId, side, quantity, unitPrice, fees,
                tradeDate, settlementDate, owner, idempotencyKey, null, null);
    }

    @Transactional
    public InvestmentTransactionResult create(
            UUID portfolioId,
            UUID instrumentId,
            InvestmentTransactionSide side,
            BigDecimal quantity,
            BigDecimal unitPrice,
            BigDecimal fees,
            LocalDate tradeDate,
            LocalDate settlementDate,
            User owner,
            String idempotencyKey,
            LotAllocationMethod allocationMethodOverride) {
        return create(portfolioId, instrumentId, side, quantity, unitPrice, fees,
                tradeDate, settlementDate, owner, idempotencyKey, allocationMethodOverride, null);
    }

    @Transactional
    public InvestmentTransactionResult create(
            UUID portfolioId,
            UUID instrumentId,
            InvestmentTransactionSide side,
            BigDecimal quantity,
            BigDecimal unitPrice,
            BigDecimal fees,
            LocalDate tradeDate,
            LocalDate settlementDate,
            User owner,
            String idempotencyKey,
            LotAllocationMethod allocationMethodOverride,
            FixedIncomeContractTerms fixedIncomeTerms) {
        return create(portfolioId, instrumentId, side, quantity, unitPrice, fees,
                tradeDate, settlementDate, owner, idempotencyKey, allocationMethodOverride,
                fixedIncomeTerms, null);
    }

    @Transactional
    public InvestmentTransactionResult create(
            UUID portfolioId,
            UUID instrumentId,
            InvestmentTransactionSide side,
            BigDecimal quantity,
            BigDecimal unitPrice,
            BigDecimal fees,
            LocalDate tradeDate,
            LocalDate settlementDate,
            User owner,
            String idempotencyKey,
            LotAllocationMethod allocationMethodOverride,
            FixedIncomeContractTerms fixedIncomeTerms,
            BigDecimal confirmedShortQuantity) {
        return createInternal(portfolioId, instrumentId, side, quantity, unitPrice, fees,
                tradeDate, settlementDate, owner, idempotencyKey, allocationMethodOverride,
                fixedIncomeTerms, confirmedShortQuantity, null, false, false, null);
    }

    @Transactional
    public InvestmentTransactionResult create(
            UUID portfolioId,
            UUID instrumentId,
            InvestmentTransactionSide side,
            BigDecimal quantity,
            BigDecimal unitPrice,
            BigDecimal fees,
            LocalDate tradeDate,
            LocalDate settlementDate,
            User owner,
            String idempotencyKey,
            LotAllocationMethod allocationMethodOverride,
            FixedIncomeContractTerms fixedIncomeTerms,
            BigDecimal confirmedShortQuantity,
            boolean cancelLaterTransactions,
            String cascadeCancellationReason) {
        return createInternal(portfolioId, instrumentId, side, quantity, unitPrice, fees,
                tradeDate, settlementDate, owner, idempotencyKey, allocationMethodOverride,
                fixedIncomeTerms, confirmedShortQuantity, null, false,
                cancelLaterTransactions, cascadeCancellationReason);
    }

    @Transactional
    public InvestmentTransactionResult createWithAccount(
            UUID portfolioId,
            UUID instrumentId,
            InvestmentTransactionSide side,
            BigDecimal quantity,
            BigDecimal unitPrice,
            BigDecimal fees,
            LocalDate tradeDate,
            LocalDate settlementDate,
            User owner,
            String idempotencyKey,
            LotAllocationMethod allocationMethodOverride,
            FixedIncomeContractTerms fixedIncomeTerms,
            BigDecimal confirmedShortQuantity,
            UUID accountId) {
        return createWithAccount(portfolioId, instrumentId, side, quantity, unitPrice, fees,
                tradeDate, settlementDate, owner, idempotencyKey, allocationMethodOverride,
                fixedIncomeTerms, confirmedShortQuantity, accountId, false, null);
    }

    @Transactional
    public InvestmentTransactionResult createWithAccount(
            UUID portfolioId,
            UUID instrumentId,
            InvestmentTransactionSide side,
            BigDecimal quantity,
            BigDecimal unitPrice,
            BigDecimal fees,
            LocalDate tradeDate,
            LocalDate settlementDate,
            User owner,
            String idempotencyKey,
            LotAllocationMethod allocationMethodOverride,
            FixedIncomeContractTerms fixedIncomeTerms,
            BigDecimal confirmedShortQuantity,
            UUID accountId,
            boolean cancelLaterTransactions,
            String cascadeCancellationReason) {
        return createInternal(portfolioId, instrumentId, side, quantity, unitPrice, fees,
                tradeDate, settlementDate, owner, idempotencyKey, allocationMethodOverride,
                fixedIncomeTerms, confirmedShortQuantity, accountId, true,
                cancelLaterTransactions, cascadeCancellationReason);
    }

    private InvestmentTransactionResult createInternal(
            UUID portfolioId,
            UUID instrumentId,
            InvestmentTransactionSide side,
            BigDecimal quantity,
            BigDecimal unitPrice,
            BigDecimal fees,
            LocalDate tradeDate,
            LocalDate settlementDate,
            User owner,
            String idempotencyKey,
            LotAllocationMethod allocationMethodOverride,
            FixedIncomeContractTerms fixedIncomeTerms,
            BigDecimal confirmedShortQuantity,
            UUID accountId,
            boolean requireAccount,
            boolean cancelLaterTransactions,
            String cascadeCancellationReason) {

        requireOwner(owner);
        if (requireAccount && accountId == null) {
            throw new IllegalArgumentException("A settlement account is required for every investment operation");
        }
        validateIdempotencyKey(idempotencyKey);
        if (portfolioId == null || instrumentId == null) {
            throw new IllegalArgumentException("Portfolio and instrument IDs are required");
        }
        validateDates(tradeDate, settlementDate);
        BigDecimal normalizedQuantity = normalizePositive(quantity, "Quantity");
        BigDecimal normalizedUnitPrice = normalizePositive(unitPrice, "Unit price");
        BigDecimal normalizedFees = normalizeNonNegative(fees, "Fees");
        if (side == null) {
            throw new IllegalArgumentException("Investment transaction side is required");
        }
        if (side != InvestmentTransactionSide.SELL && confirmedShortQuantity != null) {
            throw new IllegalArgumentException("Short-selling confirmation only applies to sale transactions");
        }
        if (side != InvestmentTransactionSide.SELL && allocationMethodOverride != null) {
            throw new IllegalArgumentException("Lot allocation method override only applies to sell transactions");
        }
        if (allocationMethodOverride != null && !List.of(LotAllocationMethod.FIFO, LotAllocationMethod.LIFO,
                LotAllocationMethod.LOWEST_TAX, LotAllocationMethod.MANUAL).contains(allocationMethodOverride)) {
            throw new IllegalArgumentException("Unsupported lot allocation method: " + allocationMethodOverride);
        }

        if (fixedIncomeTerms != null && side != InvestmentTransactionSide.BUY) {
            throw new IllegalArgumentException("Fixed-income contract terms can only be supplied for purchases");
        }
        if (fixedIncomeTerms != null) {
            fixedIncomeTerms.validate(tradeDate);
        }

        // The user lock serializes idempotency-key reservation across all portfolios owned by this user.
        User lockedOwner = userRepository.findByIdForUpdate(owner.getId())
                .orElseThrow(() -> new IllegalArgumentException("Investment transaction owner was not found"));

        // Locking the portfolio serializes position checks and trades for this portfolio.
        Portfolio portfolio = portfolioRepository.findByIdAndOwnerIdForUpdate(portfolioId, lockedOwner.getId())
                .orElseThrow(() -> new PortfolioNotFoundException(portfolioId));

        String requestFingerprint = fingerprint(
                portfolioId, instrumentId, side, normalizedQuantity, normalizedUnitPrice,
                normalizedFees, tradeDate, settlementDate, allocationMethodOverride, fixedIncomeTerms,
                confirmedShortQuantity, accountId);
        var previous = transactionRepository.findByOwnerIdAndIdempotencyKey(lockedOwner.getId(), idempotencyKey);
        if (previous.isPresent()) {
            InvestmentTransaction existing = previous.get();
            if (!requestFingerprint.equals(existing.getRequestFingerprint())) {
                throw new IdempotencyConflictException();
            }
            return new InvestmentTransactionResult(existing, true);
        }

        if (portfolio.getStatus() != com.bracco.ledgerflow.portfolio.PortfolioStatus.ACTIVE) {
            throw new PortfolioArchivedException();
        }

        InvestmentInstrument instrument = instrumentRepository.findByIdForUpdate(instrumentId)
                .orElseThrow(() -> new InstrumentNotFoundException(instrumentId));
        if (instrument.getStatus() != InstrumentStatus.ACTIVE) {
            throw new InstrumentInactiveException(instrumentId);
        }
        Account settlementAccount = null;
        if (accountId != null) {
            settlementAccount = accountRepository.findByIdAndOwnerIdForUpdate(accountId, lockedOwner.getId())
                    .orElseThrow(() -> new AccountNotFoundException(accountId));
            if (!settlementAccount.getCurrency().equals(instrument.getCurrency())) {
                throw new IllegalArgumentException("Settlement account currency must match the instrument currency");
            }
        }
        if (fixedIncomeTerms != null && instrument.getAssetClass() != com.bracco.ledgerflow.instrument.AssetClass.FIXED_INCOME) {
            throw new IllegalArgumentException("Contract terms can only be supplied for fixed-income instruments");
        }

        correctionService.cancelLaterTransactionsForNewOperation(
                lockedOwner.getId(), portfolioId, instrumentId, tradeDate,
                cancelLaterTransactions, cascadeCancellationReason);

        BigDecimal grossAmount = normalizedQuantity.multiply(normalizedUnitPrice)
                .setScale(DECIMAL_SCALE, RoundingMode.HALF_UP);
        if (grossAmount.signum() <= 0) {
            throw new IllegalArgumentException("Gross amount must be greater than zero");
        }
        ensureSupportedMoneyPrecision(grossAmount, "Gross amount");

        java.time.Instant legacyBaselineAt = lotRepository.findLegacyOpeningBaselineAt(portfolioId, instrumentId);
        if (legacyBaselineAt != null
                && tradeDate.isBefore(legacyBaselineAt.atZone(java.time.ZoneId.of("America/Sao_Paulo")).toLocalDate())) {
            throw new IllegalArgumentException(
                    "Trade date predates the FIFO lot-accounting baseline and cannot be projected safely.");
        }

        if (side == InvestmentTransactionSide.SELL) {
            List<InvestmentLot> activeLots = lotRepository.findAllActiveForReprocessing(portfolioId, instrumentId);
            boolean hasPositionAdjustedLots = activeLots.stream()
                    .anyMatch(lot -> lot.getOrigin() == InvestmentLotOrigin.CORPORATE_ACTION
                            || lot.getOrigin() == InvestmentLotOrigin.BOND_PAYMENT);
            BigDecimal availableQuantity;
            if (hasPositionAdjustedLots) {
                availableQuantity = lotRepository.findOpenLotsForUpdate(portfolioId, instrumentId)
                        .stream()
                        .map(InvestmentLot::getQuantityRemaining)
                        .reduce(BigDecimal.ZERO.setScale(DECIMAL_SCALE), BigDecimal::add)
                        .setScale(DECIMAL_SCALE, RoundingMode.HALF_UP)
                        .max(BigDecimal.ZERO);
            } else {
                BigDecimal netPosition = legacyBaselineAt == null
                        ? transactionRepository.calculateNetQuantity(
                                portfolioId, instrumentId, InvestmentTransactionStatus.CONFIRMED,
                                InvestmentTransactionSide.BUY)
                        : transactionRepository.calculateNetQuantityAfter(
                                portfolioId, instrumentId, InvestmentTransactionStatus.CONFIRMED,
                                InvestmentTransactionSide.BUY, legacyBaselineAt);
                BigDecimal legacyOpeningQuantity = lotRepository.sumLegacyOpeningQuantity(portfolioId, instrumentId);
                availableQuantity = (netPosition == null ? BigDecimal.ZERO : netPosition)
                        .add(legacyOpeningQuantity == null ? BigDecimal.ZERO : legacyOpeningQuantity)
                        .max(BigDecimal.ZERO);
            }
            BigDecimal shortQuantity = normalizedQuantity.subtract(availableQuantity).max(BigDecimal.ZERO);
            if (shortQuantity.signum() > 0 && (confirmedShortQuantity == null
                    || confirmedShortQuantity.compareTo(shortQuantity) != 0)) {
                throw new ShortSellingConfirmationRequiredException(
                        availableQuantity, normalizedQuantity, shortQuantity);
            }
            if (normalizedFees.compareTo(grossAmount) > 0) {
                throw new IllegalArgumentException("Fees cannot exceed the gross sale amount");
            }
        }

        BigDecimal netAmount = side == InvestmentTransactionSide.BUY
                ? grossAmount.add(normalizedFees)
                : grossAmount.subtract(normalizedFees);
        ensureSupportedMoneyPrecision(netAmount, "Net amount");

        InvestmentTransaction transaction = new InvestmentTransaction(
                lockedOwner,
                portfolio,
                instrument,
                settlementAccount,
                side,
                normalizedQuantity,
                normalizedUnitPrice,
                normalizedFees,
                grossAmount,
                netAmount,
                instrument.getCurrency(),
                tradeDate,
                settlementDate,
                idempotencyKey,
                requestFingerprint
        );

        if (side == InvestmentTransactionSide.SELL) {
            LotAllocationMethod selectedMethod = allocationMethodOverride == null
                    ? portfolio.getDefaultLotAllocationMethod()
                    : allocationMethodOverride;
            transaction.setAllocationMethod(selectedMethod);
        }

        InvestmentTransaction saved = transactionRepository.saveAndFlush(transaction);
        // Persist the event in the same PostgreSQL transaction as the investment transaction.
        outboxEventService.recordInvestmentTransactionCreated(saved, fixedIncomeTerms);
        // Re-fetch with the repository entity graph so the API response has portfolio and instrument metadata loaded.
        InvestmentTransaction responseReady = transactionRepository.findByIdAndOwnerId(
                saved.getId(), lockedOwner.getId())
                .orElseThrow(() -> new InvestmentTransactionNotFoundException(saved.getId()));
        return new InvestmentTransactionResult(responseReady, false);
    }

    @Transactional(readOnly = true)
    public Page<InvestmentTransaction> getAll(UUID ownerId, UUID portfolioId, Pageable pageable) {
        if (ownerId == null) {
            throw new IllegalArgumentException("Investment transaction owner is required");
        }
        if (portfolioId == null) {
            return transactionRepository.findAllByOwnerIdOrderByTradeDateDescCreatedAtDesc(ownerId, pageable);
        }
        return transactionRepository.findAllByOwnerIdAndPortfolioIdOrderByTradeDateDescCreatedAtDesc(
                ownerId, portfolioId, pageable);
    }

    @Transactional(readOnly = true)
    public InvestmentTransaction getById(UUID id, UUID ownerId) {
        if (ownerId == null) {
            throw new IllegalArgumentException("Investment transaction owner is required");
        }
        return transactionRepository.findByIdAndOwnerId(id, ownerId)
                .orElseThrow(() -> new InvestmentTransactionNotFoundException(id));
    }

    private void requireOwner(User owner) {
        if (owner == null || owner.getId() == null) {
            throw new IllegalArgumentException("Investment transaction owner is required");
        }
    }

    private void validateIdempotencyKey(String idempotencyKey) {
        if (idempotencyKey == null || idempotencyKey.isBlank() || idempotencyKey.length() > 128) {
            throw new IllegalArgumentException("A valid Idempotency-Key header is required (1-128 characters)");
        }
    }

    private void validateDates(LocalDate tradeDate, LocalDate settlementDate) {
        if (tradeDate == null || settlementDate == null) {
            throw new IllegalArgumentException("Trade date and settlement date are required");
        }
        if (settlementDate.isBefore(tradeDate)) {
            throw new IllegalArgumentException("Settlement date cannot precede trade date");
        }
    }

    private BigDecimal normalizePositive(BigDecimal value, String field) {
        if (value == null || value.signum() <= 0) {
            throw new IllegalArgumentException(field + " must be greater than zero");
        }
        return normalizeScale(value, field);
    }

    private BigDecimal normalizeNonNegative(BigDecimal value, String field) {
        if (value == null || value.signum() < 0) {
            throw new IllegalArgumentException(field + " cannot be negative");
        }
        return normalizeScale(value, field);
    }

    private BigDecimal normalizeScale(BigDecimal value, String field) {
        try {
            return value.setScale(DECIMAL_SCALE, RoundingMode.UNNECESSARY);
        } catch (ArithmeticException exception) {
            throw new IllegalArgumentException(field + " cannot have more than 8 decimal places");
        }
    }

    private void ensureSupportedMoneyPrecision(BigDecimal amount, String field) {
        if (amount.precision() - amount.scale() > 16) {
            throw new IllegalArgumentException(field + " exceeds the supported precision");
        }
    }

    private String fingerprint(
            UUID portfolioId,
            UUID instrumentId,
            InvestmentTransactionSide side,
            BigDecimal quantity,
            BigDecimal unitPrice,
            BigDecimal fees,
            LocalDate tradeDate,
            LocalDate settlementDate,
            LotAllocationMethod allocationMethodOverride,
            FixedIncomeContractTerms fixedIncomeTerms,
            BigDecimal confirmedShortQuantity,
            UUID accountId) {
        String allocationSelection = allocationMethodOverride == null ? "" : "|ALLOCATION:" + allocationMethodOverride.name();
        String termsSelection = fixedIncomeTerms == null ? "" : "|FIXED_INCOME:"
                + fixedIncomeTerms.normalizedIndexer() + "|" + fixedIncomeTerms.contractedRate() + "|"
                + fixedIncomeTerms.contractedRateUnit() + "|" + fixedIncomeTerms.issueDate() + "|"
                + fixedIncomeTerms.accrualStartDate() + "|" + fixedIncomeTerms.maturityDate() + "|"
                + fixedIncomeTerms.couponPaymentsPerYear() + "|"
                + fixedIncomeTerms.normalizedDayCountConvention() + "|" + fixedIncomeTerms.normalizedAmortizationType();
        String canonical = portfolioId + "|" + instrumentId + "|" + accountId + "|" + side + "|"
                + quantity.toPlainString() + "|" + unitPrice.toPlainString() + "|"
                + fees.toPlainString() + "|" + tradeDate + "|" + settlementDate
                + allocationSelection + termsSelection
                + (confirmedShortQuantity == null ? "" : "|CONFIRMED_SHORT_QUANTITY:"
                        + confirmedShortQuantity.toPlainString());
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(canonical.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is not available", exception);
        }
    }
}
