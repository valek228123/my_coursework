package by.bsuir.contracts.server.api.dto;

import by.bsuir.contracts.common.ContractStatus;

import java.time.LocalDate;

public record ContractFilterPayload(
        ContractStatus status,
        LocalDate endDateFrom,
        LocalDate endDateTo
) {
}

