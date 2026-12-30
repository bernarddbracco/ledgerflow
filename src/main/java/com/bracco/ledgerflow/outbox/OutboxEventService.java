package com.bracco.ledgerflow.outbox;

import com.bracco.ledgerflow.transfer.Transfer;
import com.bracco.ledgerflow.investment.InvestmentTransaction;
import com.bracco.ledgerflow.instrument.InstrumentPrice;
import com.github.f4b6a3.uuid.UuidCreator;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.stereotype.Service;
import tools.jackson.databind.json.JsonMapper;

@Service
public class OutboxEventService {

    private static final int EVENT_SCHEMA_VERSION = 1;
    private final OutboxEventRepository repository;
    private final JsonMapper jsonMapper;

    public OutboxEventService(OutboxEventRepository repository, JsonMapper jsonMapper) {
        this.repository = repository;
        this.jsonMapper = jsonMapper;
    }

    public OutboxEvent recordMarketPriceUpdated(InstrumentPrice price) {
        Instant occurredAt = Instant.now();
        var eventId = UuidCreator.getTimeOrderedEpoch();

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("priceId", price.getId());
        data.put("instrumentId", price.getInstrument().getId());
        data.put("instrumentCode", price.getInstrument().getCode());
        data.put("price", price.getPrice().toPlainString());
        data.put("currency", price.getCurrency());
        data.put("source", price.getSource());
        data.put("origin", price.getOrigin().name());
        data.put("priceType", price.getPriceType().name());
        data.put("providerReference", price.getProviderReference());
        data.put("methodology", price.getMethodology());
        data.put("manualReason", price.getManualReason());
        data.put("effectiveAt", price.getEffectiveAt());
        data.put("observedAt", price.getObservedAt());
        data.put("recordedAt", price.getRecordedAt());

        Map<String, Object> envelope = new LinkedHashMap<>();
        envelope.put("eventId", eventId);
        envelope.put("eventType", "market.price.updated");
        envelope.put("schemaVersion", EVENT_SCHEMA_VERSION);
        envelope.put("aggregateType", "Instrument");
        envelope.put("aggregateId", price.getInstrument().getId().toString());
        envelope.put("occurredAt", occurredAt);
        envelope.put("data", data);

        OutboxEvent event = new OutboxEvent(
                eventId,
                "Instrument",
                price.getInstrument().getId().toString(),
                "market.price.updated",
                EVENT_SCHEMA_VERSION,
                jsonMapper.writeValueAsString(envelope),
                occurredAt
        );
        return repository.save(event);
    }

    public OutboxEvent recordInvestmentTransactionCreated(InvestmentTransaction transaction) {
        return recordInvestmentTransactionCreated(transaction, null);
    }

    public OutboxEvent recordInvestmentTransactionCreated(
            InvestmentTransaction transaction,
            com.bracco.ledgerflow.investment.FixedIncomeContractTerms fixedIncomeTerms) {
        Instant occurredAt = Instant.now();
        var eventId = UuidCreator.getTimeOrderedEpoch();

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("transactionId", transaction.getId());
        data.put("ownerId", transaction.getOwner().getId());
        data.put("portfolioId", transaction.getPortfolio().getId());
        data.put("instrumentId", transaction.getInstrument().getId());
        data.put("instrumentCode", transaction.getInstrument().getCode());
        data.put("settlementAccountId", transaction.getSettlementAccount() == null
                ? null : transaction.getSettlementAccount().getId());
        data.put("side", transaction.getSide().name());
        data.put("allocationMethod", transaction.getAllocationMethod() == null
                ? null : transaction.getAllocationMethod().name());
        data.put("quantity", transaction.getQuantity().toPlainString());
        data.put("unitPrice", transaction.getUnitPrice().toPlainString());
        data.put("fees", transaction.getFees().toPlainString());
        data.put("grossAmount", transaction.getGrossAmount().toPlainString());
        data.put("netAmount", transaction.getNetAmount().toPlainString());
        data.put("currency", transaction.getCurrency());
        data.put("tradeDate", transaction.getTradeDate());
        data.put("settlementDate", transaction.getSettlementDate());
        if (fixedIncomeTerms != null) {
            Map<String, Object> terms = new LinkedHashMap<>();
            terms.put("indexer", fixedIncomeTerms.normalizedIndexer());
            terms.put("contractedRate", fixedIncomeTerms.contractedRate() == null
                    ? null : fixedIncomeTerms.contractedRate().toPlainString());
            terms.put("contractedRateUnit", fixedIncomeTerms.contractedRateUnit() == null
                    ? null : fixedIncomeTerms.contractedRateUnit().name());
            terms.put("issueDate", fixedIncomeTerms.issueDate());
            terms.put("accrualStartDate", fixedIncomeTerms.accrualStartDate());
            terms.put("maturityDate", fixedIncomeTerms.maturityDate());
            terms.put("couponPaymentsPerYear", fixedIncomeTerms.couponPaymentsPerYear());
            terms.put("preFixedRatePercent", fixedIncomeTerms.preFixedRatePercent() == null
                    ? null : fixedIncomeTerms.preFixedRatePercent().toPlainString());
            terms.put("yieldDayBasis", fixedIncomeTerms.yieldDayBasis());
            terms.put("yieldRateConvention", fixedIncomeTerms.yieldRateConvention());
            terms.put("dayCountConvention", fixedIncomeTerms.normalizedDayCountConvention());
            terms.put("amortizationType", fixedIncomeTerms.normalizedAmortizationType());
            data.put("fixedIncomeTerms", terms);
        }

        Map<String, Object> envelope = new LinkedHashMap<>();
        envelope.put("eventId", eventId);
        envelope.put("eventType", "investment.transaction.created");
        envelope.put("schemaVersion", EVENT_SCHEMA_VERSION);
        envelope.put("aggregateType", "Portfolio");
        envelope.put("aggregateId", transaction.getPortfolio().getId().toString());
        envelope.put("occurredAt", occurredAt);
        envelope.put("data", data);

        OutboxEvent event = new OutboxEvent(
                eventId,
                "Portfolio",
                transaction.getPortfolio().getId().toString(),
                "investment.transaction.created",
                EVENT_SCHEMA_VERSION,
                jsonMapper.writeValueAsString(envelope),
                occurredAt
        );
        return repository.save(event);
    }

    public OutboxEvent recordInvestmentTransactionCorrected(
            InvestmentTransaction transaction,
            int revision,
            String actor,
            String reason,
            String beforeValues,
            String afterValues) {
        Instant occurredAt = Instant.now();
        var eventId = UuidCreator.getTimeOrderedEpoch();
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("transactionId", transaction.getId());
        data.put("ownerId", transaction.getOwner().getId());
        data.put("portfolioId", transaction.getPortfolio().getId());
        data.put("instrumentId", transaction.getInstrument().getId());
        data.put("revision", revision);
        data.put("actor", actor);
        data.put("reason", reason);
        data.put("beforeValues", beforeValues);
        data.put("afterValues", afterValues);

        Map<String, Object> envelope = new LinkedHashMap<>();
        envelope.put("eventId", eventId);
        envelope.put("eventType", "investment.transaction.corrected");
        envelope.put("schemaVersion", EVENT_SCHEMA_VERSION);
        envelope.put("aggregateType", "Portfolio");
        envelope.put("aggregateId", transaction.getPortfolio().getId().toString());
        envelope.put("occurredAt", occurredAt);
        envelope.put("data", data);

        OutboxEvent event = new OutboxEvent(
                eventId,
                "Portfolio",
                transaction.getPortfolio().getId().toString(),
                "investment.transaction.corrected",
                EVENT_SCHEMA_VERSION,
                jsonMapper.writeValueAsString(envelope),
                occurredAt);
        return repository.save(event);
    }

    public OutboxEvent recordInvestmentTransactionCancelled(
            InvestmentTransaction transaction,
            int revision,
            String actor,
            String reason,
            String beforeValues,
            String afterValues) {
        Instant occurredAt = Instant.now();
        var eventId = UuidCreator.getTimeOrderedEpoch();
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("transactionId", transaction.getId());
        data.put("ownerId", transaction.getOwner().getId());
        data.put("portfolioId", transaction.getPortfolio().getId());
        data.put("instrumentId", transaction.getInstrument().getId());
        data.put("revision", revision);
        data.put("actor", actor);
        data.put("reason", reason);
        data.put("beforeValues", beforeValues);
        data.put("afterValues", afterValues);

        Map<String, Object> envelope = new LinkedHashMap<>();
        envelope.put("eventId", eventId);
        envelope.put("eventType", "investment.transaction.cancelled");
        envelope.put("schemaVersion", EVENT_SCHEMA_VERSION);
        envelope.put("aggregateType", "Portfolio");
        envelope.put("aggregateId", transaction.getPortfolio().getId().toString());
        envelope.put("occurredAt", occurredAt);
        envelope.put("data", data);

        OutboxEvent event = new OutboxEvent(
                eventId,
                "Portfolio",
                transaction.getPortfolio().getId().toString(),
                "investment.transaction.cancelled",
                EVENT_SCHEMA_VERSION,
                jsonMapper.writeValueAsString(envelope),
                occurredAt);
        return repository.save(event);
    }

    public OutboxEvent recordTransferCompleted(Transfer transfer) {
        Instant occurredAt = Instant.now();
        var eventId = UuidCreator.getTimeOrderedEpoch();

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("transferId", transfer.getId());
        data.put("ownerId", transfer.getOwner().getId());
        data.put("sourceAccountId", transfer.getSourceAccount().getId());
        data.put("destinationAccountId", transfer.getDestinationAccount().getId());
        // Financial amounts are strings in event contracts to preserve decimal precision.
        data.put("amount", transfer.getAmount().toPlainString());

        Map<String, Object> envelope = new LinkedHashMap<>();
        envelope.put("eventId", eventId);
        envelope.put("eventType", "account.transfer.completed");
        envelope.put("schemaVersion", EVENT_SCHEMA_VERSION);
        envelope.put("aggregateType", "Transfer");
        envelope.put("aggregateId", transfer.getId().toString());
        envelope.put("occurredAt", occurredAt);
        envelope.put("data", data);

        OutboxEvent event = new OutboxEvent(
                eventId,
                "Transfer",
                transfer.getId().toString(),
                "account.transfer.completed",
                EVENT_SCHEMA_VERSION,
                jsonMapper.writeValueAsString(envelope),
                occurredAt
        );
        return repository.save(event);
    }
}
