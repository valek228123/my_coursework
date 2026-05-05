package by.bsuir.contracts.server.session;

import by.bsuir.contracts.common.Role;

public record UserSession(long userId, String username, Role role) {
}
