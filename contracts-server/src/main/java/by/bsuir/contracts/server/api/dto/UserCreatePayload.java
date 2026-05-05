package by.bsuir.contracts.server.api.dto;

import by.bsuir.contracts.common.Role;

public record UserCreatePayload(String username, String password, Role role) {
}

