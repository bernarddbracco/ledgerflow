package com.bracco.ledgerflow.corporateaction;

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
        @Digits(integer = 12, fraction = 12) BigDecimal quantityFactor,
        @Digits(integer = 16, fraction = 8) BigDecimal subscriptionPricePerUnit
) {
}
