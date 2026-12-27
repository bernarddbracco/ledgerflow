package com.bracco.ledgerflow.investment;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class LotAccountingService {
    private static final int SCALE = 8;

    private final InvestmentLotRepository lotRepository;
    private final InvestmentLotAllocationRepository allocationRepository;

    public LotAccountingService(
            InvestmentLotRepository lotRepository,
            InvestmentLotAllocationRepository allocationRepository) {
        this.lotRepository = lotRepository;
        this.allocationRepository = allocationRepository;
    }

    /**
     * Applies the lot-side effect of a confirmed transaction. Called inside the
     * same database transaction as the position projection.
     *
     * @return acquisition cost removed by a sale; zero for a purchase.
     */
    @Transactional
    public BigDecimal apply(InvestmentTransaction transaction) {
        return apply(transaction, null);
    }

    @Transactional
    public BigDecimal apply(
            InvestmentTransaction transaction,
            FixedIncomeContractTerms fixedIncomeTerms) {
        if (transaction.getSide() == InvestmentTransactionSide.BUY) {
            if (!lotRepository.existsByPurchaseTransactionId(transaction.getId())) {
                InvestmentLot lot = new InvestmentLot(transaction);
                if (fixedIncomeTerms != null) {
                    lot.updateContractTerms(
                            fixedIncomeTerms.normalizedIndexer(),
                            fixedIncomeTerms.contractedRate(),
                            fixedIncomeTerms.contractedRateUnit() == null
                                    ? null : fixedIncomeTerms.contractedRateUnit().name(),
                            fixedIncomeTerms.maturityDate(),
                            fixedIncomeTerms.normalizedDayCountConvention(),
                            fixedIncomeTerms.normalizedAmortizationType());
                }
                lotRepository.saveAndFlush(lot);
            }
            return BigDecimal.ZERO.setScale(SCALE);
        }

        if (transaction.getSide() != InvestmentTransactionSide.SELL) {
            throw new IllegalArgumentException("Unsupported transaction side for lot accounting");
        }

        if (allocationRepository.existsByInvestmentTransactionId(transaction.getId())) {
            return allocationRepository.sumAllocatedCostBasis(transaction.getId())
                    .setScale(SCALE, RoundingMode.UNNECESSARY);
        }

        LotAllocationMethod method = transaction.getAllocationMethod();
        if (method == null) {
            method = transaction.getPortfolio().getDefaultLotAllocationMethod();
        }
        if (method != LotAllocationMethod.FIFO) {
            throw new IllegalArgumentException("Unsupported lot allocation method: " + method);
        }

        BigDecimal remaining = transaction.getQuantity().setScale(SCALE, RoundingMode.UNNECESSARY);
        BigDecimal totalCostRemoved = BigDecimal.ZERO.setScale(SCALE);
        List<InvestmentLot> lots = lotRepository.findOpenLotsForUpdate(
                transaction.getPortfolio().getId(), transaction.getInstrument().getId());

        for (InvestmentLot lot : lots) {
            if (remaining.signum() == 0) {
                break;
            }
            BigDecimal allocatedQuantity = remaining.min(lot.getQuantityRemaining());
            BigDecimal allocatedCost = lot.allocate(allocatedQuantity);
            allocationRepository.save(new InvestmentLotAllocation(
                    transaction, lot, method, allocatedQuantity, allocatedCost));
            remaining = remaining.subtract(allocatedQuantity).setScale(SCALE, RoundingMode.UNNECESSARY);
            totalCostRemoved = totalCostRemoved.add(allocatedCost).setScale(SCALE, RoundingMode.HALF_UP);
        }

        if (remaining.signum() > 0) {
            throw new InsufficientPositionException(transaction.getInstrument().getId());
        }

        lotRepository.flush();
        allocationRepository.flush();
        return totalCostRemoved;
    }
}
