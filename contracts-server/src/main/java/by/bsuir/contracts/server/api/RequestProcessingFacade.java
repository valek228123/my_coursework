package by.bsuir.contracts.server.api;

import by.bsuir.contracts.common.ActionType;
import by.bsuir.contracts.common.ContractStatus;
import by.bsuir.contracts.common.Role;
import by.bsuir.contracts.common.json.JsonUtil;
import by.bsuir.contracts.common.protocol.ApiRequest;
import by.bsuir.contracts.common.protocol.ApiResponse;
import by.bsuir.contracts.server.api.dto.ContractFilterPayload;
import by.bsuir.contracts.server.api.dto.ContractStatusSetPayload;
import by.bsuir.contracts.server.api.dto.ContractUpsertPayload;
import by.bsuir.contracts.server.api.dto.LoginPayload;
import by.bsuir.contracts.server.api.dto.RegisterPayload;
import by.bsuir.contracts.server.api.dto.SearchPayload;
import by.bsuir.contracts.server.api.dto.UserCreatePayload;
import by.bsuir.contracts.server.api.dto.UserDeletePayload;
import by.bsuir.contracts.server.domain.AppUser;
import by.bsuir.contracts.server.domain.Contract;
import by.bsuir.contracts.server.security.PasswordHasher;
import by.bsuir.contracts.server.security.RolePermissions;
import by.bsuir.contracts.server.session.SessionRegistry;
import by.bsuir.contracts.server.session.UserSession;
import com.fasterxml.jackson.databind.JsonNode;
import org.hibernate.Session;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Центральная точка маршрутизации операций (TCP JSON API).
 */
public final class RequestProcessingFacade {

    private RequestProcessingFacade() {
    }

    public static ApiResponse handle(ApiRequest req, Session db) {
        try {
            autoMarkOverdueContracts(db);
            if (req.action() == ActionType.LOGIN) {
                return login(req, db);
            }
            if (req.action() == ActionType.REGISTER) {
                return register(req, db);
            }

            UserSession us = SessionRegistry.require(req.sessionToken());
            RolePermissions.check(us.role(), req.action());
            AppUser actor = db.find(AppUser.class, us.userId());
            if (actor == null || !actor.isActive()) {
                throw new SecurityException("Учётная запись недоступна");
            }

            return switch (req.action()) {
                case USER_CREATE -> userCreate(req, db, actor);
                case USER_DELETE -> userDelete(req, db, actor);
                case USER_LIST -> userList(req, db);

                case CONTRACT_CREATE -> contractCreate(req, db, actor);
                case CONTRACT_UPDATE -> contractUpdate(req, db, us);
                case CONTRACT_DELETE -> contractDelete(req, db);
                case CONTRACT_LIST -> contractList(req, db, us);
                case CONTRACT_STATUS_SET -> contractStatusSet(req, db, us);
                case CONTRACT_SEARCH_BY_TITLE -> contractSearchByTitle(req, db, us);
                case CONTRACT_FILTER -> contractFilter(req, db, us);
                case CONTRACT_EXPIRING_SOON -> contractExpiringSoon(req, db, us);
                case CONTRACT_OVERDUE -> contractOverdue(req, db, us);

                default -> ApiResponse.fail(req.requestId(), "UNSUPPORTED", "Операция не поддерживается");
            };
        } catch (SecurityException e) {
            return ApiResponse.fail(req.requestId(), "FORBIDDEN", e.getMessage());
        } catch (IllegalArgumentException | IllegalStateException e) {
            return ApiResponse.fail(req.requestId(), "BAD_REQUEST", e.getMessage());
        } catch (Exception e) {
            return ApiResponse.fail(req.requestId(), "INTERNAL", "Внутренняя ошибка сервера");
        }
    }

    private static ApiResponse login(ApiRequest req, Session db) {
        LoginPayload p = JsonUtil.treeToValue(req.body(), LoginPayload.class);
        if (p.username() == null || p.password() == null) {
            throw new IllegalArgumentException("Логин и пароль обязательны");
        }
        AppUser user = db.createQuery("from AppUser u where u.username = :n", AppUser.class)
                .setParameter("n", p.username().trim())
                .uniqueResultOptional()
                .orElseThrow(() -> new SecurityException("Неверные учётные данные"));
        if (!user.isActive() || !PasswordHasher.verify(p.password(), user.getPasswordHash())) {
            throw new SecurityException("Неверные учётные данные");
        }
        String token = SessionRegistry.register(new UserSession(user.getId(), user.getUsername(), user.getRole()));
        JsonNode body = JsonUtil.mapper().valueToTree(Map.of(
                "token", token,
                "username", user.getUsername(),
                "role", user.getRole().name()
        ));
        return ApiResponse.ok(req.requestId(), body);
    }

    /** Регистрация доступна всем: создаётся MANAGER. ADMIN создаётся только сидером/админом. */
    private static ApiResponse register(ApiRequest req, Session db) {
        RegisterPayload p = JsonUtil.treeToValue(req.body(), RegisterPayload.class);
        if (p.username() == null || p.password() == null) {
            throw new IllegalArgumentException("Логин и пароль обязательны");
        }
        String username = validateUsername(p.username());
        validatePassword(p.password());
        long exists = db.createQuery("select count(*) from AppUser u where u.username = :n", Long.class)
                .setParameter("n", username)
                .getSingleResult();
        if (exists > 0) {
            throw new IllegalArgumentException("Пользователь уже существует");
        }
        AppUser u = new AppUser();
        u.setUsername(username);
        u.setPasswordHash(PasswordHasher.hash(p.password()));
        u.setRole(Role.MANAGER);
        u.setEmail(null);
        db.persist(u);
        return ApiResponse.ok(req.requestId(), ResponseBodies.userBrief(u));
    }

    private static ApiResponse userCreate(ApiRequest req, Session db, AppUser actor) {
        UserCreatePayload p = JsonUtil.treeToValue(req.body(), UserCreatePayload.class);
        if (p.username() == null || p.password() == null || p.role() == null) {
            throw new IllegalArgumentException("username, password, role обязательны");
        }
        String username = validateUsername(p.username());
        validatePassword(p.password());
        long exists = db.createQuery("select count(*) from AppUser u where u.username = :n", Long.class)
                .setParameter("n", username)
                .getSingleResult();
        if (exists > 0) {
            throw new IllegalArgumentException("Пользователь уже существует");
        }
        AppUser u = new AppUser();
        u.setUsername(username);
        u.setPasswordHash(PasswordHasher.hash(p.password()));
        u.setRole(p.role());
        u.setEmail(null);
        db.persist(u);
        return ApiResponse.ok(req.requestId(), ResponseBodies.userBrief(u));
    }

    private static ApiResponse userDelete(ApiRequest req, Session db, AppUser actor) {
        UserDeletePayload p = JsonUtil.treeToValue(req.body(), UserDeletePayload.class);
        if (p.userId() == actor.getId()) {
            throw new IllegalArgumentException("Нельзя удалить самого себя");
        }
        AppUser u = db.get(AppUser.class, p.userId());
        if (u == null) {
            throw new IllegalArgumentException("Пользователь не найден");
        }
        if (u.getRole() == Role.ADMIN) {
            Long adminsCount = db.createQuery(
                            "select count(a.id) from AppUser a where a.role = :role and a.active = true",
                            Long.class
                    )
                    .setParameter("role", Role.ADMIN)
                    .getSingleResult();
            if (adminsCount != null && adminsCount <= 1) {
                throw new IllegalStateException("Нельзя удалить последнего активного администратора");
            }
        }
        Long contractsCount = db.createQuery(
                        "select count(c.id) from Contract c where c.createdBy.id = :uid",
                        Long.class
                )
                .setParameter("uid", p.userId())
                .getSingleResult();
        if (contractsCount != null && contractsCount > 0) {
            if (Boolean.TRUE.equals(p.deleteContracts())) {
                db.createMutationQuery("delete from Contract c where c.createdBy.id = :uid")
                        .setParameter("uid", p.userId())
                        .executeUpdate();
                runNativeMutationSafe(db, "delete from contracts where created_by_id = :uid", p.userId(), null);
            } else if (p.transferToUserId() != null) {
                long transferId = p.transferToUserId();
                if (transferId <= 0 || transferId == p.userId()) {
                    throw new IllegalArgumentException("Укажите корректного пользователя для переназначения договоров");
                }
                AppUser target = db.get(AppUser.class, transferId);
                if (target == null || !target.isActive()) {
                    throw new IllegalArgumentException("Пользователь для переназначения не найден или неактивен");
                }
                db.createMutationQuery("update Contract c set c.createdBy = :target where c.createdBy.id = :uid")
                        .setParameter("target", target)
                        .setParameter("uid", p.userId())
                        .executeUpdate();
                runNativeMutationSafe(
                        db,
                        "update contracts set created_by_id = :target where created_by_id = :uid",
                        p.userId(),
                        transferId
                );
            } else {
                throw new IllegalStateException(
                        "У пользователя есть договоры (" + contractsCount + "). " +
                                "Выберите действие: удалить вместе с договорами или переназначить договоры другому пользователю."
                );
            }
        }
        // Очищаем уведомления удаляемого пользователя (для старой/внешней таблицы notifications).
        runNativeMutationSafe(db, "delete from notifications where user_id = :uid", p.userId(), null);
        try {
            db.remove(u);
            // Принудительно отправляем SQL в БД здесь, чтобы дать пользователю понятную ошибку
            // в ответе API, а не общее "Ошибка обработки запроса" на этапе commit.
            db.flush();
        } catch (Exception ex) {
            String details = rootCauseMessage(ex);
            throw new IllegalStateException(
                    "Не удалось удалить пользователя. Причина: " + details
            );
        }
        return ApiResponse.ok(req.requestId(), JsonUtil.mapper().valueToTree(Map.of("deleted", true)));
    }

    private static void validatePassword(String password) {
        String pass = password == null ? "" : password;
        if (pass.length() < 8 || pass.length() > 72) {
            throw new IllegalArgumentException("Пароль должен быть длиной от 8 до 72 символов");
        }
        if (!pass.chars().anyMatch(Character::isUpperCase)) {
            throw new IllegalArgumentException("Пароль должен содержать хотя бы одну заглавную букву");
        }
        if (!pass.chars().anyMatch(Character::isLowerCase)) {
            throw new IllegalArgumentException("Пароль должен содержать хотя бы одну строчную букву");
        }
        if (!pass.chars().anyMatch(Character::isDigit)) {
            throw new IllegalArgumentException("Пароль должен содержать хотя бы одну цифру");
        }
    }

    private static String validateUsername(String usernameRaw) {
        String username = usernameRaw == null ? "" : usernameRaw;
        if (username.isBlank()) {
            throw new IllegalArgumentException("Логин обязателен");
        }
        if (!username.equals(username.trim()) || username.chars().anyMatch(Character::isWhitespace)) {
            throw new IllegalArgumentException("Логин не должен содержать пробелы в начале, конце или внутри");
        }
        return username;
    }

    private static ApiResponse userList(ApiRequest req, Session db) {
        List<AppUser> users = db.createQuery("from AppUser u order by u.id", AppUser.class).getResultList();
        List<JsonNode> nodes = users.stream().map(ResponseBodies::userBrief).collect(Collectors.toList());
        return ApiResponse.ok(req.requestId(), JsonUtil.mapper().valueToTree(Map.of("items", nodes)));
    }

    private static ApiResponse contractCreate(ApiRequest req, Session db, AppUser actor) {
        ContractUpsertPayload p = JsonUtil.treeToValue(req.body(), ContractUpsertPayload.class);
        validateContractPayload(p);
        if (p.endDate().isBefore(LocalDate.now())) {
            throw new IllegalArgumentException("Для нового договора дата окончания не может быть раньше сегодняшней");
        }
        ensureContractNumberUnique(db, p.number().trim(), null);
        Contract c = new Contract();
        c.setNumber(p.number().trim());
        c.setTitle(p.title().trim());
        c.setEndDate(p.endDate());
        c.setStatus(p.status() != null ? p.status() : ContractStatus.ACTIVE);
        c.setCreatedBy(actor);
        normalizeOverdueStatus(c);
        db.persist(c);
        return ApiResponse.ok(req.requestId(), ResponseBodies.contract(c));
    }

    private static ApiResponse contractUpdate(ApiRequest req, Session db, UserSession us) {
        ContractUpsertPayload p = JsonUtil.treeToValue(req.body(), ContractUpsertPayload.class);
        if (p.id() == null) {
            throw new IllegalArgumentException("id обязателен");
        }
        validateContractPayload(p);
        ensureContractNumberUnique(db, p.number().trim(), p.id());
        Contract c = db.get(Contract.class, p.id());
        if (c == null) {
            throw new IllegalArgumentException("Договор не найден");
        }
        ensureContractAccess(c, us);
        c.setNumber(p.number().trim());
        c.setTitle(p.title().trim());
        c.setEndDate(p.endDate());
        if (p.status() != null) {
            c.setStatus(p.status());
        }
        normalizeOverdueStatus(c);
        c.touch();
        return ApiResponse.ok(req.requestId(), ResponseBodies.contract(c));
    }

    private static ApiResponse contractDelete(ApiRequest req, Session db) {
        long id = req.body().path("contractId").asLong(0);
        if (id <= 0) {
            throw new IllegalArgumentException("contractId обязателен");
        }
        Contract c = db.get(Contract.class, id);
        if (c == null) {
            throw new IllegalArgumentException("Договор не найден");
        }
        db.remove(c);
        return ApiResponse.ok(req.requestId(), JsonUtil.mapper().valueToTree(Map.of("deleted", true)));
    }

    private static ApiResponse contractList(ApiRequest req, Session db, UserSession us) {
        String hql = "from Contract c";
        if (us.role() == Role.MANAGER) {
            hql += " where c.createdBy.id = :uid";
        }
        hql += " order by c.endDate";
        var q = db.createQuery(hql, Contract.class);
        if (us.role() == Role.MANAGER) {
            q.setParameter("uid", us.userId());
        }
        List<Contract> list = q.getResultList();
        list.forEach(RequestProcessingFacade::normalizeOverdueStatus);
        List<JsonNode> nodes = list.stream().map(ResponseBodies::contract).collect(Collectors.toList());
        return ApiResponse.ok(req.requestId(), JsonUtil.mapper().valueToTree(Map.of("items", nodes)));
    }

    private static ApiResponse contractStatusSet(ApiRequest req, Session db, UserSession us) {
        ContractStatusSetPayload p = JsonUtil.treeToValue(req.body(), ContractStatusSetPayload.class);
        Contract c = db.get(Contract.class, p.contractId());
        if (c == null) {
            throw new IllegalArgumentException("Договор не найден");
        }
        ensureContractAccess(c, us);
        c.setStatus(p.status());
        normalizeOverdueStatus(c);
        c.touch();
        return ApiResponse.ok(req.requestId(), ResponseBodies.contract(c));
    }

    private static ApiResponse contractSearchByTitle(ApiRequest req, Session db, UserSession us) {
        SearchPayload p = JsonUtil.treeToValue(req.body(), SearchPayload.class);
        String q = p.query() == null ? "" : p.query().trim();
        if (q.length() < 2) {
            throw new IllegalArgumentException("Минимум 2 символа для поиска");
        }
        String like = "%" + q.toLowerCase() + "%";
        String hql = "from Contract c where lower(c.title) like :q";
        if (us.role() == Role.MANAGER) {
            hql += " and c.createdBy.id = :uid";
        }
        var query = db.createQuery(hql + " order by c.endDate", Contract.class)
                .setParameter("q", like);
        if (us.role() == Role.MANAGER) {
            query.setParameter("uid", us.userId());
        }
        List<Contract> list = query.setMaxResults(200).getResultList();
        list.forEach(RequestProcessingFacade::normalizeOverdueStatus);
        List<JsonNode> nodes = list.stream().map(ResponseBodies::contract).collect(Collectors.toList());
        return ApiResponse.ok(req.requestId(), JsonUtil.mapper().valueToTree(Map.of("items", nodes)));
    }

    private static ApiResponse contractFilter(ApiRequest req, Session db, UserSession us) {
        ContractFilterPayload p = JsonUtil.treeToValue(req.body(), ContractFilterPayload.class);
        String hql = "from Contract c where 1=1";
        if (us.role() == Role.MANAGER) {
            hql += " and c.createdBy.id = :uid";
        }
        if (p.status() != null) {
            hql += " and c.status = :st";
        }
        if (p.endDateFrom() != null) {
            hql += " and c.endDate >= :d1";
        }
        if (p.endDateTo() != null) {
            hql += " and c.endDate <= :d2";
        }
        var q = db.createQuery(hql + " order by c.endDate", Contract.class);
        if (us.role() == Role.MANAGER) {
            q.setParameter("uid", us.userId());
        }
        if (p.status() != null) {
            q.setParameter("st", p.status());
        }
        if (p.endDateFrom() != null) {
            q.setParameter("d1", p.endDateFrom());
        }
        if (p.endDateTo() != null) {
            q.setParameter("d2", p.endDateTo());
        }
        List<Contract> list = q.getResultList();
        list.forEach(RequestProcessingFacade::normalizeOverdueStatus);
        List<JsonNode> nodes = list.stream().map(ResponseBodies::contract).collect(Collectors.toList());
        return ApiResponse.ok(req.requestId(), JsonUtil.mapper().valueToTree(Map.of("items", nodes)));
    }

    private static ApiResponse contractExpiringSoon(ApiRequest req, Session db, UserSession us) {
        LocalDate today = LocalDate.now();
        LocalDate horizon = today.plusDays(3);
        String hql = "from Contract c where c.endDate between :t1 and :t2 and c.status = :st";
        if (us.role() == Role.MANAGER) {
            hql += " and c.createdBy.id = :uid";
        }
        var q = db.createQuery(hql + " order by c.endDate", Contract.class)
                .setParameter("t1", today)
                .setParameter("t2", horizon)
                .setParameter("st", ContractStatus.ACTIVE);
        if (us.role() == Role.MANAGER) {
            q.setParameter("uid", us.userId());
        }
        List<Contract> list = q.getResultList();
        list.forEach(RequestProcessingFacade::normalizeOverdueStatus);
        List<JsonNode> nodes = list.stream().map(ResponseBodies::contract).collect(Collectors.toList());
        return ApiResponse.ok(req.requestId(), JsonUtil.mapper().valueToTree(Map.of("items", nodes)));
    }

    private static ApiResponse contractOverdue(ApiRequest req, Session db, UserSession us) {
        LocalDate today = LocalDate.now();
        String hql = "from Contract c where (c.status = :overdue or (c.endDate < :t and c.status <> :done))";
        if (us.role() == Role.MANAGER) {
            hql += " and c.createdBy.id = :uid";
        }
        var q = db.createQuery(hql + " order by c.endDate", Contract.class)
                .setParameter("t", today)
                .setParameter("done", ContractStatus.COMPLETED)
                .setParameter("overdue", ContractStatus.OVERDUE);
        if (us.role() == Role.MANAGER) {
            q.setParameter("uid", us.userId());
        }
        List<Contract> list = q.getResultList();
        list.forEach(RequestProcessingFacade::normalizeOverdueStatus);
        List<JsonNode> nodes = list.stream().map(ResponseBodies::contract).collect(Collectors.toList());
        return ApiResponse.ok(req.requestId(), JsonUtil.mapper().valueToTree(Map.of("items", nodes)));
    }

    private static void validateContractPayload(ContractUpsertPayload p) {
        if (p.number() == null || p.number().isBlank()) {
            throw new IllegalArgumentException("Номер договора обязателен");
        }
        if (p.title() == null || p.title().isBlank()) {
            throw new IllegalArgumentException("Название договора обязательно");
        }
        if (p.endDate() == null) {
            throw new IllegalArgumentException("Дата окончания обязательна");
        }
    }

    private static void ensureContractNumberUnique(Session db, String number, Long excludeContractId) {
        String hql = "select count(c.id) from Contract c where c.number = :num";
        if (excludeContractId != null) {
            hql += " and c.id <> :id";
        }
        var q = db.createQuery(hql, Long.class).setParameter("num", number);
        if (excludeContractId != null) {
            q.setParameter("id", excludeContractId);
        }
        Long count = q.getSingleResult();
        if (count != null && count > 0) {
            throw new IllegalArgumentException("Договор с номером '" + number + "' уже существует");
        }
    }

    private static void ensureContractAccess(Contract c, UserSession us) {
        if (us.role() == Role.MANAGER) {
            if (c.getCreatedBy() == null || c.getCreatedBy().getId() != us.userId()) {
                throw new SecurityException("Нет доступа к этому договору");
            }
        }
    }

    private static void normalizeOverdueStatus(Contract c) {
        if (c.getStatus() != ContractStatus.COMPLETED
                && c.getEndDate() != null
                && c.getEndDate().isBefore(LocalDate.now())) {
            c.setStatus(ContractStatus.OVERDUE);
        }
    }

    private static void autoMarkOverdueContracts(Session db) {
        db.createMutationQuery(
                        "update Contract c set c.status = :overdue " +
                                "where c.endDate < :today " +
                                "and c.status <> :completed " +
                                "and c.status <> :overdue"
                )
                .setParameter("overdue", ContractStatus.OVERDUE)
                .setParameter("completed", ContractStatus.COMPLETED)
                .setParameter("today", LocalDate.now())
                .executeUpdate();
    }

    private static String rootCauseMessage(Throwable t) {
        Throwable cur = t;
        while (cur.getCause() != null) {
            cur = cur.getCause();
        }
        String msg = cur.getMessage();
        if (msg == null || msg.isBlank()) {
            return cur.getClass().getSimpleName();
        }
        return msg;
    }

    private static void runNativeMutationSafe(Session db, String sql, long uid, Long targetId) {
        try {
            var q = db.createNativeMutationQuery(sql)
                    .setParameter("uid", uid);
            if (targetId != null) {
                q.setParameter("target", targetId);
            }
            q.executeUpdate();
        } catch (Exception ignored) {
            // Таблица может отсутствовать в некоторых схемах — это не критично.
        }
    }
}

