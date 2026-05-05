package by.bsuir.contracts.server.api.dto;

public record UserDeletePayload(long userId, Boolean deleteContracts, Long transferToUserId) {
}

