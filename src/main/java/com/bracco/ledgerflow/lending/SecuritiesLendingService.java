package com.bracco.ledgerflow.lending;

import com.bracco.ledgerflow.account.Account;
import com.bracco.ledgerflow.account.AccountNotFoundException;
import com.bracco.ledgerflow.account.AccountRepository;
import com.bracco.ledgerflow.instrument.AssetClass;
import com.bracco.ledgerflow.instrument.InstrumentNotFoundException;
import com.bracco.ledgerflow.instrument.InstrumentStatus;
import com.bracco.ledgerflow.instrument.InvestmentInstrument;
import com.bracco.ledgerflow.instrument.InvestmentInstrumentRepository;
import com.bracco.ledgerflow.investment.InvestmentLot;
import com.bracco.ledgerflow.investment.InvestmentLotRepository;
import com.bracco.ledgerflow.lending.dto.CreateSecuritiesLendingRequest;
import com.bracco.ledgerflow.portfolio.Portfolio;
import com.bracco.ledgerflow.portfolio.PortfolioArchivedException;
import com.bracco.ledgerflow.portfolio.PortfolioNotFoundException;
import com.bracco.ledgerflow.portfolio.PortfolioRepository;
import com.bracco.ledgerflow.user.User;
import com.bracco.ledgerflow.user.UserRepository;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class SecuritiesLendingService {
    private final UserRepository userRepository;
    private final PortfolioRepository portfolioRepository;
    private final InvestmentInstrumentRepository instrumentRepository;
    private final AccountRepository accountRepository;
    private final InvestmentLotRepository lotRepository;
    private final SecuritiesLendingContractRepository contractRepository;

    public SecuritiesLendingService(
            UserRepository userRepository,
            PortfolioRepository portfolioRepository,
            InvestmentInstrumentRepository instrumentRepository,
            AccountRepository accountRepository,
            InvestmentLotRepository lotRepository,
            SecuritiesLendingContractRepository contractRepository) {
        this.userRepository = userRepository;
        this.portfolioRepository = portfolioRepository;
        this.instrumentRepository = instrumentRepository;
        this.accountRepository = accountRepository;
        this.lotRepository = lotRepository;
        this.contractRepository = contractRepository;
    }

    @Transactional
    public SecuritiesLendingContract create(UUID ownerId, CreateSecuritiesLendingRequest request) {
        if (ownerId == null || request == null || request.portfolioId() == null
                || request.instrumentId() == null || request.accountId() == null) {
            throw new IllegalArgumentException("Owner, portfolio, instrument and settlement account are required");
        }
        User owner = userRepository.findByIdForUpdate(ownerId)
                .orElseThrow(() -> new IllegalArgumentException("Securities lending owner was not found"));
        Portfolio portfolio = portfolioRepository.findByIdAndOwnerIdForUpdate(request.portfolioId(), ownerId)
                .orElseThrow(() -> new PortfolioNotFoundException(request.portfolioId()));
        if (portfolio.getStatus() != com.bracco.ledgerflow.portfolio.PortfolioStatus.ACTIVE) {
            throw new PortfolioArchivedException();
        }
        InvestmentInstrument instrument = instrumentRepository.findByIdForUpdate(request.instrumentId())
                .orElseThrow(() -> new InstrumentNotFoundException(request.instrumentId()));
        if (instrument.getStatus() != InstrumentStatus.ACTIVE) {
            throw new IllegalArgumentException("Only active instruments can be lent or borrowed");
        }
        if (instrument.getAssetClass() != AssetClass.EQUITY && instrument.getAssetClass() != AssetClass.ETF) {
            throw new IllegalArgumentException("Securities lending is currently supported for stocks and ETFs only");
        }
        Account account = accountRepository.findByIdAndOwnerIdForUpdate(request.accountId(), ownerId)
                .orElseThrow(() -> new AccountNotFoundException(request.accountId()));
        if (!account.getCurrency().equals(instrument.getCurrency())) {
            throw new IllegalArgumentException("Settlement account currency must match the instrument currency");
        }
        if (request.direction() == LendingDirection.LEND) {
            List<InvestmentLot> openLots = lotRepository.findOpenLotsForUpdate(portfolio.getId(), instrument.getId());
            BigDecimal ownedQuantity = openLots.stream()
                    .map(InvestmentLot::getQuantityRemaining)
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
            BigDecimal alreadyLent = contractRepository.sumOpenLentQuantity(ownerId, portfolio.getId(), instrument.getId());
            BigDecimal availableToLend = ownedQuantity.subtract(alreadyLent == null ? BigDecimal.ZERO : alreadyLent);
            if (request.quantity() == null || request.quantity().compareTo(availableToLend) > 0) {
                throw new IllegalArgumentException("Lending quantity exceeds the available unencumbered position");
            }
        }
        if (request.direction() == null || request.startDate() == null) {
            throw new IllegalArgumentException("Lending direction and start date are required");
        }
        if (request.endDate() != null && request.endDate().isBefore(request.startDate())) {
            throw new IllegalArgumentException("End date cannot precede start date");
        }
        BigDecimal quantity = normalizePositive(request.quantity(), "Quantity");
        BigDecimal annualFeeRate = normalizePositive(request.annualFeeRate(), "Annual fee rate");
        BigDecimal collateralPercent = request.collateralPercent() == null
                ? null : normalizeNonNegative(request.collateralPercent(), "Collateral percentage");

        SecuritiesLendingContract contract = new SecuritiesLendingContract(
                owner, portfolio, instrument, account, request.direction(), quantity, annualFeeRate,
                collateralPercent, request.startDate(), request.endDate(),
                normalizeOptional(request.counterparty()), normalizeOptional(request.contractReference()),
                normalizeOptional(request.notes()));
        return contractRepository.saveAndFlush(contract);
    }

    @Transactional(readOnly = true)
    public List<SecuritiesLendingContract> list(UUID ownerId, UUID portfolioId) {
        if (ownerId == null || portfolioId == null) {
            throw new IllegalArgumentException("Owner and portfolio are required");
        }
        portfolioRepository.findByIdAndOwnerId(portfolioId, ownerId)
                .orElseThrow(() -> new PortfolioNotFoundException(portfolioId));
        return contractRepository.findAllByOwnerIdAndPortfolioIdOrderByStartDateDescCreatedAtDesc(ownerId, portfolioId);
    }

    @Transactional
    public SecuritiesLendingContract close(UUID ownerId, UUID contractId, String reason) {
        if (ownerId == null || contractId == null || reason == null || reason.isBlank()) {
            throw new IllegalArgumentException("Owner, contract and close reason are required");
        }
        SecuritiesLendingContract contract = contractRepository.findByIdAndOwnerIdForUpdate(contractId, ownerId)
                .orElseThrow(() -> new IllegalArgumentException("Securities lending contract was not found"));
        contract.close(reason.trim());
        return contractRepository.saveAndFlush(contract);
    }

    private BigDecimal normalizePositive(BigDecimal value, String field) {
        if (value == null || value.signum() <= 0) throw new IllegalArgumentException(field + " must be greater than zero");
        try {
            return value.setScale(8, RoundingMode.UNNECESSARY);
        } catch (ArithmeticException exception) {
            throw new IllegalArgumentException(field + " cannot have more than 8 decimal places");
        }
    }

    private BigDecimal normalizeNonNegative(BigDecimal value, String field) {
        if (value == null || value.signum() < 0) throw new IllegalArgumentException(field + " cannot be negative");
        try {
            return value.setScale(8, RoundingMode.UNNECESSARY);
        } catch (ArithmeticException exception) {
            throw new IllegalArgumentException(field + " cannot have more than 8 decimal places");
        }
    }

    private String normalizeOptional(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
