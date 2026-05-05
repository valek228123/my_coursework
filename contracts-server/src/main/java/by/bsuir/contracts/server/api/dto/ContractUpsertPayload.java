package by.bsuir.contracts.server.api.dto;

import by.bsuir.contracts.common.ContractStatus;

import java.time.LocalDate;

public record ContractUpsertPayload(
        Long id,
        String number,
        String title,
        LocalDate endDate,
        ContractStatus status
) {
}

