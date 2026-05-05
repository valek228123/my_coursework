package by.bsuir.contracts.server.persistence;

import by.bsuir.contracts.server.config.ApplicationConfig;
import by.bsuir.contracts.server.domain.AppUser;
import by.bsuir.contracts.server.domain.Contract;
import org.hibernate.SessionFactory;
import org.hibernate.boot.MetadataSources;
import org.hibernate.boot.registry.StandardServiceRegistryBuilder;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Фабрика SessionFactory (паттерн Singleton по смыслу — один экземпляр на процесс).
 */
public final class HibernateFactory {

    private static volatile SessionFactory sessionFactory;

    private HibernateFactory() {
    }

    public static SessionFactory getSessionFactory() {
        if (sessionFactory == null) {
            synchronized (HibernateFactory.class) {
                if (sessionFactory == null) {
                    sessionFactory = build();
                }
            }
        }
        return sessionFactory;
    }

    public static void shutdown() {
        if (sessionFactory != null) {
            sessionFactory.close();
            sessionFactory = null;
        }
    }

    private static SessionFactory build() {
        ApplicationConfig cfg = ApplicationConfig.getInstance();
        Map<String, Object> settings = new HashMap<>();
        applyJdbcVendor(settings, cfg.dbUrl());
        settings.put("hibernate.connection.url", cfg.dbUrl());
        settings.put("hibernate.connection.username", cfg.dbUser());
        settings.put("hibernate.connection.password", cfg.dbPassword());
        settings.put("hibernate.hbm2ddl.auto", "update");
        settings.put("hibernate.show_sql", "false");
        settings.put("hibernate.format_sql", "true");
        settings.put("hibernate.jdbc.batch_size", "20");
        settings.put("hibernate.order_inserts", "true");
        settings.put("hibernate.order_updates", "true");

        var registry = new StandardServiceRegistryBuilder()
                .applySettings(settings)
                .build();

        return new MetadataSources(registry)
                .addAnnotatedClass(AppUser.class)
                .addAnnotatedClass(Contract.class)
                .buildMetadata()
                .buildSessionFactory();
    }

    /**
     * Выбор JDBC-драйвера по URL. Диалект Hibernate подбирает сам (без hibernate.dialect — меньше предупреждений в логе).
     */
    private static void applyJdbcVendor(Map<String, Object> settings, String jdbcUrl) {
        String u = jdbcUrl.toLowerCase(Locale.ROOT);
        if (u.contains("mysql")) {
            settings.put("hibernate.connection.driver_class", "com.mysql.cj.jdbc.Driver");
        } else {
            settings.put("hibernate.connection.driver_class", "org.h2.Driver");
        }
    }
}
