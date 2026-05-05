package by.bsuir.contracts.server;

import by.bsuir.contracts.server.bootstrap.DatabaseSeeder;
import by.bsuir.contracts.server.config.ApplicationConfig;
import by.bsuir.contracts.server.net.TcpSocketServer;
import by.bsuir.contracts.server.persistence.HibernateFactory;
import org.hibernate.SessionFactory;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Точка входа сервера: конфигурация без перекомпиляции (properties / env / -D), пул потоков TCP.
 */
public final class ContractsServerApplication {

    private static final Logger log = LoggerFactory.getLogger(ContractsServerApplication.class);

    public static void main(String[] args) {
        if (args.length > 0) {
            try {
                int p = Integer.parseInt(args[0].trim());
                System.setProperty("contracts.server.port", String.valueOf(p));
            } catch (NumberFormatException ignored) {
                log.warn("Некорректный аргумент порта, используется конфигурация по умолчанию");
            }
        }
        ApplicationConfig cfg = ApplicationConfig.getInstance();
        SessionFactory sf = HibernateFactory.getSessionFactory();
        DatabaseSeeder.seedIfEmpty(sf);

        int pool = Math.max(4, Runtime.getRuntime().availableProcessors() * 2);
        TcpSocketServer server = new TcpSocketServer(cfg.serverPort(), sf, pool);
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            HibernateFactory.shutdown();
        }));
        server.startBlocking();
    }
}
