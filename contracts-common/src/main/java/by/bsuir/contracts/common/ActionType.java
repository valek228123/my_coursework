package by.bsuir.contracts.common;

/**
 * Высокоуровневые операции сервера (use cases), не сводящиеся к «голому» CRUD.
 */
public enum ActionType {
    LOGIN,
    REGISTER,

    // contracts (manager/admin)
    CONTRACT_CREATE,
    CONTRACT_UPDATE,
    CONTRACT_DELETE,
    CONTRACT_LIST,
    CONTRACT_STATUS_SET,
    CONTRACT_SEARCH_BY_TITLE,
    CONTRACT_FILTER,
    CONTRACT_EXPIRING_SOON,   // <= 3 days
    CONTRACT_OVERDUE,         // endDate < today and not completed

    // users (admin)
    USER_CREATE,
    USER_DELETE,
    USER_LIST
}
