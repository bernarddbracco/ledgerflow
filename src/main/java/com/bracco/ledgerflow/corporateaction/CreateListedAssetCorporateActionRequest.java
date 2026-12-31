package com.bracco.ledgerflow.corporateaction;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

public record CreateListedAssetCorporateActionRequest(
        @NotNull UUID instrumentId,
        @NotNull ListedAssetCorporateActionService.EventType eventType,
        @NotBlank @Size(max = 200) String nickname,
        LocalDate announcedDate,
        @NotNull LocalDate dateCom,
        @NotNull LocalDate exDate,
        LocalDate paymentDate,
        @NotBlank @Size(min = 3, max = 3) String currency,
        @Digits(integer = 16, fraction = 8) BigDecimal amountPerUnit,
        @Digits(integer = 16, fraction = 8) BigDecimal taxPerUnit,
        @DecimalMax("100.000000") @Digits(integer = 3, fraction = 6) BigDecimal interestPercent,
        @Digits(integer = 12, fraction = 12) BigDecimal quantityFactor,
        @Digits(integer = 16, fraction = 8) BigDecimal subscriptionPricePerUnit
) {
    public CreateListedAssetCorporateActionRequest(
            UUID instrumentId, ListedAssetCorporateActionService.EventType eventType,
            String nickname, LocalDate announcedDate, LocalDate dateCom, LocalDate exDate,
            LocalDate paymentDate, String currency, BigDecimal amountPerUnit, BigDecimal taxPerUnit,
            BigDecimal quantityFactor, BigDecimal subscriptionPricePerUnit) {
        this(instrumentId, eventType, nickname, announcedDate, dateCom, exDate, paymentDate,
                currency, amountPerUnit, taxPerUnit, null, quantityFactor, subscriptionPricePerUnit);
    }
}
