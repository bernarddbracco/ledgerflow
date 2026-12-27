package com.bracco.ledgerflow.investor.dto;

import com.bracco.ledgerflow.investor.Investor;
import com.bracco.ledgerflow.investor.InvestorStatus;
import com.bracco.ledgerflow.investor.InvestorType;
import java.time.Instant;
import java.util.UUID;

public record InvestorResponse(
        UUID id,
        InvestorType type,
        String name,
        String documentNumber,
        String email,
        String phone,
        InvestorStatus status,
        Instant createdAt,
        Instant updatedAt
) {

    public static InvestorResponse from(Investor investor) {
        return new InvestorResponse(
                investor.getId(),
                investor.getType(),
                investor.getName(),
                investor.getDocumentNumber(),
                investor.getEmail(),
                investor.getPhone(),
                investor.getStatus(),
                investor.getCreatedAt(),
                investor.getUpdatedAt()
        );
    }
}
