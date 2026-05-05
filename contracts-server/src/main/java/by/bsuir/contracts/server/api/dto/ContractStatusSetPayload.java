package by.bsuir.contracts.server.api.dto;

import by.bsuir.contracts.common.ContractStatus;

public record ContractStatusSetPayload(long contractId, ContractStatus status) {
}

