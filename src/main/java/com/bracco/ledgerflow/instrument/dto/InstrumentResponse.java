package com.bracco.ledgerflow.instrument.dto;

import com.bracco.ledgerflow.instrument.AssetClass;
import com.bracco.ledgerflow.instrument.FundType;
import com.bracco.ledgerflow.instrument.FundDomicile;
import com.bracco.ledgerflow.instrument.InstrumentStatus;
import com.bracco.ledgerflow.instrument.InvestmentInstrument;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

public record InstrumentResponse(
        UUID id,
        String code,
        String name,
        AssetClass assetClass,
        String currency,
        String isin,
        String cvmCnpj,
        String cvmFundRegistrationId,
        String cvmClassRegistrationId,
        String cvmSubclassId,
        String issuer,
        String exchange,
        LocalDate maturityDate,
        BigDecimal futuresPointValue,
        FundType fundType,
        FundDomicile fundDomicile,
        InstrumentStatus status,
        Instant createdAt,
        Instant updatedAt,
        String personalName,
        boolean editableByCurrentUser
) {

    public static InstrumentResponse from(InvestmentInstrument instrument) {
        return from(instrument, null, false);
    }

    public static InstrumentResponse from(InvestmentInstrument instrument, String personalName) {
        return from(instrument, personalName, false);
    }

    public static InstrumentResponse from(InvestmentInstrument instrument, String personalName, boolean editableByCurrentUser) {
        return new InstrumentResponse(
                instrument.getId(),
                instrument.getCode(),
                instrument.getName(),
                instrument.getAssetClass(),
                instrument.getCurrency(),
                instrument.getIsin(),
                instrument.getCvmCnpj(),
                instrument.getCvmFundRegistrationId(),
                instrument.getCvmClassRegistrationId(),
                instrument.getCvmSubclassId(),
                instrument.getIssuer(),
                instrument.getExchange(),
                instrument.getMaturityDate(),
                instrument.getFuturesPointValue(),
                instrument.getFundType(),
                instrument.getFundDomicile(),
                instrument.getStatus(),
                instrument.getCreatedAt(),
                instrument.getUpdatedAt(),
                personalName,
                editableByCurrentUser
        );
    }
}
