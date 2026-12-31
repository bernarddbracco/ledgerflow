package com.bracco.ledgerflow.investment;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.Comparator;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class LotAccountingService {
    private static final int SCALE = 8;
    private static final ThreadLocal<Map<UUID, BigDecimal>> MANUAL_ALLOCATION_PLAN = new ThreadLocal<>();

    public static void setManualAllocationPlan(Map<UUID, BigDecimal> allocations) {
        if (allocations == null || allocations.isEmpty()) throw new IllegalArgumentException("Manual allocation plan is required");
        MANUAL_ALLOCATION_PLAN.set(Map.copyOf(allocations));
    }

    public static void clearManualAllocationPlan() { MANUAL_ALLOCATION_PLAN.remove(); }

    private final InvestmentLotRepository lotRepository;
    private final InvestmentLotAllocationRepository allocationRepository;

    public LotAccountingService(
            InvestmentLotRepository lotRepository,
            InvestmentLotAllocationRepository allocationRepository) {
        this.lotRepository = lotRepository;
        this.allocationRepository = allocationRepository;
    }

    @Transactional
    public LotAccountingResult apply(InvestmentTransaction transaction) {
        return apply(transaction, null, 1);
    }

    @Transactional
    public LotAccountingResult apply(
            InvestmentTransaction transaction,
            FixedIncomeContractTerms fixedIncomeTerms) {
        return apply(transaction, fixedIncomeTerms, 1);
    }

    @Transactional
    public LotAccountingResult apply(
            InvestmentTransaction transaction,
            FixedIncomeContractTerms fixedIncomeTerms,
            int calculationRevision) {
        if (calculationRevision <= 0) {
            throw new IllegalArgumentException("Calculation revision must be positive");
        }
        if (transaction.getSide() == InvestmentTransactionSide.BUY) {
            return applyBuy(transaction, fixedIncomeTerms, calculationRevision);
        }
        if (transaction.getSide() == InvestmentTransactionSide.SELL) {
            return applySell(transaction, calculationRevision);
        }
        throw new IllegalArgumentException("Unsupported transaction side for lot accounting");
    }

    private LotAccountingResult applyBuy(
            InvestmentTransaction transaction,
            FixedIncomeContractTerms fixedIncomeTerms,
            int calculationRevision) {
        if (allocationRepository.existsByInvestmentTransactionId(transaction.getId())) {
            BigDecimal coveredShortProceeds = zeroIfNull(
                    allocationRepository.sumAllocatedCostBasis(transaction.getId()));
            return new LotAccountingResult(BigDecimal.ZERO.setScale(SCALE), coveredShortProceeds);
        }

        BigDecimal remaining = transaction.getQuantity().setScale(SCALE, RoundingMode.UNNECESSARY);
        BigDecimal totalShortProceeds = BigDecimal.ZERO.setScale(SCALE);
        List<InvestmentLot> shortLots = lotRepository.findOpenShortLotsForUpdate(
                transaction.getPortfolio().getId(), transaction.getInstrument().getId());
        LotAllocationMethod method = transaction.getPortfolio().getDefaultLotAllocationMethod();

        for (InvestmentLot lot : shortLots) {
            if (remaining.signum() == 0) {
                break;
            }
            BigDecimal allocatedQuantity = remaining.min(lot.getQuantityRemaining());
            BigDecimal allocatedProceeds = lot.allocate(allocatedQuantity);
            allocationRepository.save(new InvestmentLotAllocation(
                    transaction, lot, method, allocatedQuantity, allocatedProceeds, calculationRevision));
            remaining = remaining.subtract(allocatedQuantity).setScale(SCALE, RoundingMode.UNNECESSARY);
            totalShortProceeds = totalShortProceeds.add(allocatedProceeds).setScale(SCALE, RoundingMode.HALF_UP);
        }

        if (remaining.signum() > 0 && !lotRepository.existsActivePurchaseLot(transaction.getId())) {
            BigDecimal remainingCostByQuantity = proportionalAmount(
                    transaction.getNetAmount(), remaining, transaction.getQuantity());
            InvestmentLot lot = new InvestmentLot(transaction, remaining, remainingCostByQuantity, calculationRevision);
            if (fixedIncomeTerms != null) {
                lot.updateContractTerms(
                        fixedIncomeTerms.normalizedIndexer(),
                        fixedIncomeTerms.contractedRate(),
                        fixedIncomeTerms.contractedRateUnit() == null
                                ? null : fixedIncomeTerms.contractedRateUnit().name(),
                        fixedIncomeTerms.issueDate(),
                        fixedIncomeTerms.accrualStartDate(),
                        fixedIncomeTerms.maturityDate(),
                        fixedIncomeTerms.couponPaymentsPerYear(),
                        fixedIncomeTerms.preFixedRatePercent(),
                        fixedIncomeTerms.yieldDayBasis(),
                        fixedIncomeTerms.yieldRateConvention(),
                        fixedIncomeTerms.normalizedDayCountConvention(),
                        fixedIncomeTerms.normalizedAmortizationType());
            }
            lotRepository.saveAndFlush(lot);
        }

        lotRepository.flush();
        allocationRepository.flush();
        return new LotAccountingResult(BigDecimal.ZERO.setScale(SCALE), totalShortProceeds);
    }

    private LotAccountingResult applySell(InvestmentTransaction transaction, int calculationRevision) {
        if (allocationRepository.existsByInvestmentTransactionId(transaction.getId())) {
            BigDecimal longCostRemoved = allocationRepository.sumAllocatedCostBasis(transaction.getId())
                    .setScale(SCALE, RoundingMode.UNNECESSARY);
            BigDecimal shortProceeds = lotRepository.findActiveByShortOpeningTransactionId(transaction.getId())
                    .map(InvestmentLot::getOriginalCostBasis)
                    .orElse(BigDecimal.ZERO.setScale(SCALE));
            return new LotAccountingResult(longCostRemoved, shortProceeds);
        }

        LotAllocationMethod method = transaction.getAllocationMethod();
        if (method == null) {
            method = transaction.getPortfolio().getDefaultLotAllocationMethod();
        }
        BigDecimal remaining = transaction.getQuantity().setScale(SCALE, RoundingMode.UNNECESSARY);
        BigDecimal totalCostRemoved = BigDecimal.ZERO.setScale(SCALE);
        List<InvestmentLot> lots = lotRepository.findOpenLotsForUpdate(
                transaction.getPortfolio().getId(), transaction.getInstrument().getId());
        Map<UUID, BigDecimal> configuredPlan = MANUAL_ALLOCATION_PLAN.get();
        boolean useConfiguredPlan = (method == LotAllocationMethod.MANUAL || method == LotAllocationMethod.LOWEST_TAX)
                && configuredPlan != null && !configuredPlan.isEmpty();
        Map<UUID, BigDecimal> manualPlan = useConfiguredPlan ? configuredPlan : Map.of();
        if (method == LotAllocationMethod.MANUAL || useConfiguredPlan) {
            if (manualPlan.values().stream().reduce(BigDecimal.ZERO, BigDecimal::add)
                    .compareTo(transaction.getQuantity()) != 0) {
                throw new IllegalArgumentException("Configured lot allocations must match the transaction quantity exactly");
            }
        } else if (method == LotAllocationMethod.LIFO) {
            lots.sort(Comparator.comparing(InvestmentLot::getAcquisitionDate).reversed()
                    .thenComparing(InvestmentLot::getId, Comparator.reverseOrder()));
        } else if (method == LotAllocationMethod.LOWEST_TAX) {
            // Use the highest remaining unit cost first: for the same sale price this minimizes
            // realized positive gain. The preview remains authoritative and includes the applicable tax rule.
            lots.sort(Comparator
                    .comparing((InvestmentLot lot) -> lot.getRemainingCostBasis()
                            .divide(lot.getQuantityRemaining(), SCALE, RoundingMode.HALF_UP))
                    .reversed()
                    .thenComparing(InvestmentLot::getAcquisitionDate)
                    .thenComparing(InvestmentLot::getId));
        } else if (method != LotAllocationMethod.FIFO) {
            throw new IllegalArgumentException("Unsupported lot allocation method: " + method);
        }

        for (InvestmentLot lot : lots) {
            if (remaining.signum() == 0) {
                break;
            }
            BigDecimal allocatedQuantity = useConfiguredPlan
                    ? manualPlan.getOrDefault(lot.getId(), BigDecimal.ZERO)
                    : remaining.min(lot.getQuantityRemaining());
            if (allocatedQuantity.signum() == 0) continue;
            if (allocatedQuantity.signum() < 0 || allocatedQuantity.compareTo(lot.getQuantityRemaining()) > 0) {
                throw new IllegalArgumentException("Manual allocation exceeds the available lot quantity");
            }
            BigDecimal allocatedCost = lot.allocate(allocatedQuantity);
            allocationRepository.save(new InvestmentLotAllocation(
                    transaction, lot, method, allocatedQuantity, allocatedCost, calculationRevision));
            remaining = remaining.subtract(allocatedQuantity).setScale(SCALE, RoundingMode.UNNECESSARY);
            totalCostRemoved = totalCostRemoved.add(allocatedCost).setScale(SCALE, RoundingMode.HALF_UP);
        }

        BigDecimal shortProceeds = BigDecimal.ZERO.setScale(SCALE);
        if (useConfiguredPlan && remaining.signum() > 0) {
            throw new IllegalArgumentException("Manual allocations refer to unavailable lots or insufficient quantity");
        }
        if (remaining.signum() > 0) {
            shortProceeds = proportionalAmount(transaction.getNetAmount(), remaining, transaction.getQuantity());
            if (!lotRepository.existsActiveShortOpeningLot(transaction.getId())) {
                lotRepository.saveAndFlush(InvestmentLot.shortOpening(transaction, remaining, shortProceeds, calculationRevision));
            }
        }

        lotRepository.flush();
        allocationRepository.flush();
        return new LotAccountingResult(totalCostRemoved, shortProceeds);
    }

    private BigDecimal zeroIfNull(BigDecimal value) {
        return (value == null ? BigDecimal.ZERO : value).setScale(SCALE, RoundingMode.UNNECESSARY);
    }

    private BigDecimal proportionalAmount(BigDecimal total, BigDecimal part, BigDecimal whole) {
        if (part.compareTo(whole) == 0) {
            return total.setScale(SCALE, RoundingMode.UNNECESSARY);
        }
        return total.multiply(part).divide(whole, SCALE, RoundingMode.HALF_UP);
    }
}
