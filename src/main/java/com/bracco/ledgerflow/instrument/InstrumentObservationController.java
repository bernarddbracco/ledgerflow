package com.bracco.ledgerflow.instrument;

import com.bracco.ledgerflow.portfolio.PortfolioService;
import com.bracco.ledgerflow.user.CurrentUserService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class InstrumentObservationController {
    private final CurrentUserService currentUser;
    private final PortfolioService portfolios;
    private final InstrumentService instruments;
    private final InstrumentObservationService observations;
    private final PortfolioInstrumentAliasRepository aliases;
    private final UserInstrumentPriceRepository prices;

    public InstrumentObservationController(CurrentUserService currentUser, PortfolioService portfolios,
            InstrumentService instruments, InstrumentObservationService observations,
            PortfolioInstrumentAliasRepository aliases, UserInstrumentPriceRepository prices) {
        this.currentUser = currentUser;
        this.portfolios = portfolios;
        this.instruments = instruments;
        this.observations = observations;
        this.aliases = aliases;
        this.prices = prices;
    }

    @GetMapping("/api/portfolios/{portfolioId}/instruments/{instrumentId}/alias")
    public AliasResponse getAlias(@PathVariable UUID portfolioId, @PathVariable UUID instrumentId,
            @AuthenticationPrincipal Object principal) {
        portfolios.getById(portfolioId, currentUser.getAuthenticatedUser(principal).getId());
        instruments.getById(instrumentId);
        return aliases.findByPortfolioIdAndInstrumentId(portfolioId, instrumentId)
                .map(AliasResponse::from).orElse(new AliasResponse(portfolioId, instrumentId, null, null));
    }

    @PutMapping("/api/portfolios/{portfolioId}/instruments/{instrumentId}/alias")
    public AliasResponse setAlias(@PathVariable UUID portfolioId, @PathVariable UUID instrumentId,
            @Valid @RequestBody AliasRequest request, @AuthenticationPrincipal Object principal) {
        portfolios.getById(portfolioId, currentUser.getAuthenticatedUser(principal).getId());
        instruments.getById(instrumentId);
        return AliasResponse.from(observations.nameForPortfolio(portfolioId, instrumentId, request.alias()));
    }

    @DeleteMapping("/api/portfolios/{portfolioId}/instruments/{instrumentId}/alias")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @org.springframework.transaction.annotation.Transactional
    public void removeAlias(@PathVariable UUID portfolioId, @PathVariable UUID instrumentId,
            @AuthenticationPrincipal Object principal) {
        portfolios.getById(portfolioId, currentUser.getAuthenticatedUser(principal).getId());
        instruments.getById(instrumentId);
        aliases.findByPortfolioIdAndInstrumentId(portfolioId, instrumentId).ifPresent(aliases::delete);
    }

    @GetMapping("/api/instruments/{instrumentId}/personal-prices")
    public List<PersonalPriceResponse> priceHistory(@PathVariable UUID instrumentId,
            @AuthenticationPrincipal Object principal) {
        UUID userId = currentUser.getAuthenticatedUser(principal).getId();
        instruments.getById(instrumentId);
        return prices.findByUserIdAndInstrumentIdAndReferenceDateLessThanEqualOrderByReferenceDateDesc(
                userId, instrumentId, LocalDate.of(9999, 12, 31)).stream()
                .map(PersonalPriceResponse::from).toList();
    }

    @PostMapping("/api/instruments/{instrumentId}/personal-prices")
    @ResponseStatus(HttpStatus.CREATED)
    public PersonalPriceResponse recordPrice(@PathVariable UUID instrumentId,
            @Valid @RequestBody PersonalPriceRequest request, @AuthenticationPrincipal Object principal) {
        UUID userId = currentUser.getAuthenticatedUser(principal).getId();
        var instrument = instruments.getById(instrumentId);
        if (!instrument.getCurrency().equals(request.currency().toUpperCase(Locale.ROOT))) {
            throw new IllegalArgumentException("Price currency must match the instrument currency");
        }
        return PersonalPriceResponse.from(observations.recordManualPrice(userId, instrumentId,
                request.price(), request.currency(), request.referenceDate(), request.reason()));
    }

    public record AliasRequest(@NotBlank @Size(max = 150) String alias) {}
    public record AliasResponse(UUID portfolioId, UUID instrumentId, String alias, Instant updatedAt) {
        static AliasResponse from(PortfolioInstrumentAlias entry) {
            return new AliasResponse(entry.getPortfolioId(), entry.getInstrumentId(), entry.getAlias(), entry.getUpdatedAt());
        }
    }
    public record PersonalPriceRequest(
            @NotNull @DecimalMin(value = "0", inclusive = false) @Digits(integer = 16, fraction = 8) BigDecimal price,
            @NotBlank @Pattern(regexp = "[A-Za-z]{3}") String currency,
            @NotNull LocalDate referenceDate, @NotBlank @Size(max = 500) String reason) {}
    public record PersonalPriceResponse(UUID id, UUID instrumentId, BigDecimal price, String currency,
            PriceType priceType, LocalDate referenceDate, Instant recordedAt, String origin, String reason,
            Instant supersededAt) {
        static PersonalPriceResponse from(UserInstrumentPrice entry) {
            return new PersonalPriceResponse(entry.getId(), entry.getInstrumentId(), entry.getPrice(),
                    entry.getCurrency(), entry.getPriceType(), entry.getReferenceDate(), entry.getRecordedAt(),
                    entry.getOrigin(), entry.getReason(), entry.getSupersededAt());
        }
    }
}
