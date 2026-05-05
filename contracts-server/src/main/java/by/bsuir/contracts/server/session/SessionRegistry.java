package by.bsuir.contracts.server.session;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Хранение активных сессий (после успешного LOGIN).
 */
public final class SessionRegistry {

    private static final Map<String, UserSession> BY_TOKEN = new ConcurrentHashMap<>();

    private SessionRegistry() {
    }

    public static String register(UserSession session) {
        String token = UUID.randomUUID().toString();
        BY_TOKEN.put(token, session);
        return token;
    }

    public static Optional<UserSession> resolve(String token) {
        if (token == null || token.isBlank()) {
            return Optional.empty();
        }
        return Optional.ofNullable(BY_TOKEN.get(token));
    }

    public static UserSession require(String token) {
        return resolve(token).orElseThrow(() -> new SecurityException("Требуется вход в систему"));
    }

    public static void invalidate(String token) {
        if (token != null) {
            BY_TOKEN.remove(token);
        }
    }

    public static void clearForTests() {
        BY_TOKEN.clear();
    }
}
