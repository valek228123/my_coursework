package by.bsuir.contracts.server.config;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Objects;
import java.util.Properties;

/**
 * Загрузка настроек из classpath и внешнего файла (без изменения кода).
 * Приоритет: переменные окружения → системные свойства (-D) → файл contracts-server.properties рядом с JAR → application.properties в classpath.
 */
public final class ApplicationConfig {

    private static volatile ApplicationConfig instance;

    private final int serverPort;
    private final String dbUrl;
    private final String dbUser;
    private final String dbPassword;

    private ApplicationConfig(int serverPort, String dbUrl, String dbUser, String dbPassword) {
        this.serverPort = serverPort;
        this.dbUrl = dbUrl;
        this.dbUser = dbUser;
        this.dbPassword = dbPassword;
    }

    public static ApplicationConfig getInstance() {
        if (instance == null) {
            synchronized (ApplicationConfig.class) {
                if (instance == null) {
                    instance = load();
                }
            }
        }
        return instance;
    }

    /** Сброс для тестов */
    public static void resetForTests() {
        instance = null;
    }

    private static ApplicationConfig load() {
        Properties props = new Properties();
        try (InputStream in = ApplicationConfig.class.getClassLoader()
                .getResourceAsStream("application.properties")) {
            if (in != null) {
                // Внутренний файл — только ASCII; UTF-8 на будущее
                try (Reader r = new InputStreamReader(in, StandardCharsets.UTF_8)) {
                    props.load(r);
                }
            }
        } catch (IOException e) {
            throw new IllegalStateException("Не удалось прочитать application.properties", e);
        }

        Path external = Path.of("contracts-server.properties");
        if (Files.isRegularFile(external)) {
            // Внешний файл: UTF-8, иначе кириллица в пароле ломается (load(InputStream) = ISO-8859-1)
            try (Reader r = Files.newBufferedReader(external, StandardCharsets.UTF_8)) {
                props.load(r);
            } catch (IOException e) {
                throw new IllegalStateException("Ошибка чтения contracts-server.properties", e);
            }
        }

        int port = Integer.parseInt(firstNonBlank(
                System.getenv("CONTRACTS_SERVER_PORT"),
                System.getProperty("contracts.server.port"),
                props.getProperty("contracts.server.port", "9000")));

        String dbUrl = firstNonBlank(
                System.getenv("CONTRACTS_DB_URL"),
                System.getProperty("contracts.db.url"),
                props.getProperty("contracts.db.url"));

        String dbUser = firstNonBlank(
                System.getenv("CONTRACTS_DB_USER"),
                System.getProperty("contracts.db.user"),
                props.getProperty("contracts.db.user", "sa"));

        String dbPassword = Objects.requireNonNullElse(
                firstNonBlankNullable(System.getenv("CONTRACTS_DB_PASSWORD"), System.getProperty("contracts.db.password")),
                props.getProperty("contracts.db.password", ""));
        dbPassword = normalizeSecret(dbPassword);

        return new ApplicationConfig(port, dbUrl, dbUser, dbPassword);
    }

    private static String firstNonBlank(String... values) {
        for (String v : values) {
            if (v != null && !v.isBlank()) {
                return v.trim();
            }
        }
        throw new IllegalStateException("Отсутствует обязательный параметр конфигурации");
    }

    private static String firstNonBlankNullable(String... values) {
        for (String v : values) {
            if (v != null && !v.isBlank()) {
                return v.trim();
            }
        }
        return null;
    }

    /** Убирает пробелы и BOM в начале пароля из файла. */
    private static String normalizeSecret(String s) {
        if (s == null) {
            return "";
        }
        String t = s.trim();
        if (!t.isEmpty() && t.charAt(0) == '\uFEFF') {
            t = t.substring(1);
        }
        return t;
    }

    public int serverPort() {
        return serverPort;
    }

    public String dbUrl() {
        return dbUrl.toLowerCase(Locale.ROOT).startsWith("jdbc:") ? dbUrl : "jdbc:" + dbUrl;
    }

    public String dbUser() {
        return dbUser;
    }

    public String dbPassword() {
        return dbPassword;
    }
}
