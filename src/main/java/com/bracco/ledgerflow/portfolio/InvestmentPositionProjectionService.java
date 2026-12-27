package com.bracco.ledgerflow.portfolio;

import com.bracco.ledgerflow.investment.InvestmentTransactionSide;
import com.bracco.ledgerflow.investment.InvestmentTransaction;
import com.bracco.ledgerflow.investment.InvestmentTransactionNotFoundException;
import com.bracco.ledgerflow.investment.InvestmentTransactionRepository;
import com.bracco.ledgerflow.investment.LotAccountingService;
import com.bracco.ledgerflow.investment.LotAccountingResult;
import com.bracco.ledgerflow.investment.FixedIncomeContractTerms;
import com.bracco.ledgerflow.investment.ContractedRateUnit;
import com.bracco.ledgerflow.instrument.InstrumentNotFoundException;
import com.bracco.ledgerflow.instrument.InvestmentInstrument;
import com.bracco.ledgerflow.instrument.InvestmentInstrumentRepository;
import com.bracco.ledgerflow.instrument.InstrumentPriceRepository;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;

@Service
public class InvestmentPositionProjectionService {

    private final PortfolioRepository portfolioRepository;
    private final InvestmentInstrumentRepository instrumentRepository;
    private final PortfolioPositionRepository positionRepository;
    private final InstrumentPriceRepository instrumentPriceRepository;
    private final InvestmentTransactionRepository transactionRepository;
    private final LotAccountingService lotAccountingService;

    public InvestmentPositionProjectionService(
            PortfolioRepository portfolioRepository,
            InvestmentInstrumentRepository instrumentRepository,
            PortfolioPositionRepository positionRepository,
            InstrumentPriceRepository instrumentPriceRepository,
            InvestmentTransactionRepository transactionRepository,
            LotAccountingService lotAccountingService) {
        this.portfolioRepository = portfolioRepository;
        this.instrumentRepository = instrumentRepository;
        this.positionRepository = positionRepository;
        this.instrumentPriceRepository = instrumentPriceRepository;
        this.transactionRepository = transactionRepository;
        this.lotAccountingService = lotAccountingService;
    }

    @Transactional
    public void applyInvestmentTransactionCreated(JsonNode event) {
        JsonNode data = event.get("data");
        if (data == null || !data.isObject()) {
            throw new IllegalArgumentException("Investment transaction event data is required");
        }

        UUID ownerId = UUID.fromString(requiredText(data, "ownerId"));
        UUID portfolioId = UUID.fromString(requiredText(data, "portfolioId"));
        UUID instrumentId = UUID.fromString(requiredText(data, "instrumentId"));
        UUID eventId = UUID.fromString(requiredText(event, "eventId"));
        UUID transactionId = UUID.fromString(requiredText(data, "transactionId"));
        InvestmentTransactionSide side = InvestmentTransactionSide.valueOf(requiredText(data, "side"));
        BigDecimal quantity = new BigDecimal(requiredText(data, "quantity"));
        BigDecimal netAmount = new BigDecimal(requiredText(data, "netAmount"));
        String currency = requiredText(data, "currency");
        Instant eventAt = Instant.parse(requiredText(event, "occurredAt"));

        // Serializes projection updates for all instruments within one portfolio.
        Portfolio portfolio = portfolioRepository.findByIdAndOwnerIdForUpdate(portfolioId, ownerId)
                .orElseThrow(() -> new PortfolioNotFoundException(portfolioId));
        InvestmentInstrument instrument = instrumentRepository.findById(instrumentId)
                .orElseThrow(() -> new InstrumentNotFoundException(instrumentId));
        if (!instrument.getCurrency().equals(currency)) {
            throw new IllegalStateException("Transaction currency does not match the instrument currency");
        }

        PortfolioPosition position = positionRepository
                .findByPortfolioIdAndInstrumentIdForUpdate(portfolioId, instrumentId)
                .orElseGet(() -> new PortfolioPosition(portfolio, instrument, currency));

        if (!position.getCurrency().equals(currency)) {
            throw new IllegalStateException("A portfolio position cannot mix instrument currencies");
        }

        InvestmentTransaction transaction = transactionRepository.findByIdAndOwnerId(transactionId, ownerId)
                .orElseThrow(() -> new InvestmentTransactionNotFoundException(transactionId));
        LotAccountingResult lotAccounting = lotAccountingService.apply(
                transaction, readFixedIncomeTerms(data.get("fixedIncomeTerms")));
        position.apply(side, quantity, netAmount, lotAccounting, eventId, eventAt);
        // A price snapshot may have been committed before this transaction event was consumed.
        instrumentPriceRepository.findTopByInstrumentIdAndStatusOrderByEffectiveAtDescRecordedAtDesc(
                        instrumentId, com.bracco.ledgerflow.instrument.InstrumentPriceStatus.ACTIVE)
                .ifPresent(latestPrice -> position.updateMarketPrice(
                        latestPrice.getPrice(),
                        latestPrice.getCurrency(),
                        latestPrice.getEffectiveAt(),
                        latestPrice.getId(),
                        latestPrice.getRecordedAt()
                ));
        positionRepository.saveAndFlush(position);
    }

    @Transactional(readOnly = true)
    public java.util.List<PortfolioPosition> getPositions(UUID portfolioId, UUID ownerId) {
        if (ownerId == null) {
            throw new IllegalArgumentException("Portfolio owner is required");
        }
        portfolioRepository.findByIdAndOwnerId(portfolioId, ownerId)
                .orElseThrow(() -> new PortfolioNotFoundException(portfolioId));
        return positionRepository.findAllByPortfolioAndOwner(portfolioId, ownerId);
    }

    private FixedIncomeContractTerms readFixedIncomeTerms(JsonNode node) {
        if (node == null || node.isNull()) {
            return null;
        }
        String indexer = optionalText(node, "indexer");
        String rate = optionalText(node, "contractedRate");
        String rateUnit = optionalText(node, "contractedRateUnit");
        String maturity = optionalText(node, "maturityDate");
        String dayCount = optionalText(node, "dayCountConvention");
        String amortization = optionalText(node, "amortizationType");
        return new FixedIncomeContractTerms(
                indexer,
                rate == null ? null : new BigDecimal(rate),
                rateUnit == null ? null : ContractedRateUnit.valueOf(rateUnit),
                maturity == null ? null : java.time.LocalDate.parse(maturity),
                dayCount,
                amortization
        );
    }

    private String optionalText(JsonNode node, String field) {
        JsonNode value = node.get(field);
        return value == null || value.isNull() ? null : value.asString();
    }

    private String requiredText(JsonNode node, String field) {
        JsonNode value = node.get(field);
        if (value == null || !value.isString() || value.asString().isBlank()) {
            throw new IllegalArgumentException("Investment transaction event field '" + field + "' is required");
        }
        return value.asString();
    }
}
