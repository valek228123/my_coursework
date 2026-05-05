package by.bsuir.contracts.server.security;

import by.bsuir.contracts.common.ActionType;
import by.bsuir.contracts.common.Role;

import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

/**
 * Матрица прав по ролям (авторизация).
 */
public final class RolePermissions {

    private static final Map<Role, Set<ActionType>> ALLOWED = new EnumMap<>(Role.class);

    static {
        for (Role r : Role.values()) {
            ALLOWED.put(r, EnumSet.noneOf(ActionType.class));
        }
        // без сессии
        allow(Role.ADMIN, ActionType.LOGIN, ActionType.REGISTER);
        allow(Role.MANAGER, ActionType.LOGIN, ActionType.REGISTER);

        // менеджер: все операции по договорам
        allow(Role.MANAGER,
                ActionType.CONTRACT_CREATE,
                ActionType.CONTRACT_UPDATE,
                ActionType.CONTRACT_LIST,
                ActionType.CONTRACT_STATUS_SET,
                ActionType.CONTRACT_SEARCH_BY_TITLE,
                ActionType.CONTRACT_FILTER,
                ActionType.CONTRACT_EXPIRING_SOON,
                ActionType.CONTRACT_OVERDUE
        );

        // админ: всё менеджера + управление пользователями + удаление договоров + просмотр всех договоров
        allow(Role.ADMIN, ActionType.values());
    }

    private static void allow(Role role, ActionType... actions) {
        ALLOWED.get(role).addAll(Set.of(actions));
    }

    private RolePermissions() {
    }

    public static void check(Role role, ActionType action) {
        Set<ActionType> set = ALLOWED.get(role);
        if (set == null || !set.contains(action)) {
            throw new SecurityException("Недостаточно прав для операции: " + action);
        }
    }
}
