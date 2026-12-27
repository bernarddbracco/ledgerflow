package com.bracco.ledgerflow.portfolio;

import com.bracco.ledgerflow.instrument.InstrumentPriceRepository;
import com.bracco.ledgerflow.instrument.InstrumentPriceStatus;
import com.bracco.ledgerflow.instrument.PriceOrigin;
import com.bracco.ledgerflow.instrument.PriceType;
import com.bracco.ledgerflow.instrument.UserInstrumentPriceRepository;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Calculates a valuation view without changing transaction, cost or position history. */
@Service
public class PortfolioValuationService {

    private static final ZoneId MARKET_ZONE = ZoneId.of("America/Sao_Paulo");
    private final InstrumentPriceRepository officialPrices;
    private final UserInstrumentPriceRepository personalPrices;

    public PortfolioValuationService(InstrumentPriceRepository officialPrices,
            UserInstrumentPriceRepository personalPrices) {
        this.officialPrices = officialPrices;
        this.personalPrices = personalPrices;
    }

    @Transactional(readOnly = true)
    public Optional<Result> calculate(PortfolioPosition position, LocalDate asOf,
            ValuationPriceSelection.Policy policy) {
        var instrumentId = position.getInstrument().getId();
        var ownerId = position.getPortfolio().getOwner().getId();
        var currency = position.getCurrency();
        var endOfDay = asOf.plusDays(1).atStartOfDay(MARKET_ZONE).toInstant().minusNanos(1);

        Optional<ValuationPriceSelection.Observation> official = Optional.empty();
        Optional<ValuationPriceSelection.Observation> personal = Optional.empty();
        if (policy != ValuationPriceSelection.Policy.PERSONAL_ONLY) {
            official = officialPrices
                    .findFirstByInstrumentIdAndStatusAndOriginInAndEffectiveAtLessThanEqualOrderByEffectiveAtDescRecordedAtDesc(
                            instrumentId, InstrumentPriceStatus.ACTIVE,
                            List.of(PriceOrigin.OFFICIAL_PROVIDER, PriceOrigin.LICENSED_PROVIDER), endOfDay)
                    .map(price -> new ValuationPriceSelection.Observation(price.getPrice(), price.getCurrency(),
                            price.getEffectiveAt().atZone(MARKET_ZONE).toLocalDate(), price.getRecordedAt(),
                            ValuationPriceSelection.Source.OFFICIAL, price.getEffectiveAt()));
        }
        if (policy != ValuationPriceSelection.Policy.OFFICIAL_ONLY) {
            personal = personalPrices
                    .findFirstByUserIdAndInstrumentIdAndCurrencyAndPriceTypeAndReferenceDateLessThanEqualAndSupersededAtIsNullOrderByReferenceDateDescRecordedAtDesc(
                            ownerId, instrumentId, currency, PriceType.MANUAL, asOf)
                    .map(price -> new ValuationPriceSelection.Observation(price.getPrice(), price.getCurrency(),
                            price.getReferenceDate(), price.getRecordedAt(), ValuationPriceSelection.Source.PERSONAL));
        }
        return ValuationPriceSelection.select(policy, asOf, currency, official, personal)
                .map(price -> new Result(price, PositionValuation.calculate(
                        position.getQuantity(), position.getCostBasis(), price.price())));
    }

    public record Result(ValuationPriceSelection.Observation price, PositionValuation valuation) {}
}
