package com.bracco.ledgerflow.account.dto;

import com.bracco.ledgerflow.account.Account;
import com.bracco.ledgerflow.account.AccountType;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record AccountResponse(
        UUID id,
        String accountNumber,
        String accountHolder,
        BigDecimal balance,
        UUID institutionId,
        String institutionName,
        String compeCode,
        String ispb,
        String currency,
        AccountType accountType,
        Instant createdAt
) {

    public static AccountResponse from(Account account) {
        return new AccountResponse(
                account.getId(),
                account.getAccountNumber(),
                account.getAccountHolder(),
                account.getBalance(),
                account.getInstitution().getId(),
                account.getInstitution().getName(),
                account.getInstitution().getCompeCode(),
                account.getInstitution().getIspb(),
                account.getCurrency(),
                account.getAccountType(),
                account.getCreatedAt()
        );
    }
}