package by.bsuir.contracts.server.net;

import org.hibernate.SessionFactory;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.net.ServerSocket;
import java.net.Socket;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

public class TcpSocketServer {

    private static final Logger log = LoggerFactory.getLogger(TcpSocketServer.class);

    private final int port;
    private final SessionFactory sessionFactory;
    private final ExecutorService workers;
    private final AtomicBoolean running = new AtomicBoolean(false);

    public TcpSocketServer(int port, SessionFactory sessionFactory, int poolSize) {
        this.port = port;
        this.sessionFactory = sessionFactory;
        this.workers = Executors.newFixedThreadPool(poolSize);
    }

    public void startBlocking() {
        running.set(true);
        try (ServerSocket serverSocket = new ServerSocket(port)) {
            log.info("TCP-сервер слушает порт {}", port);
            while (running.get()) {
                Socket client = serverSocket.accept();
                client.setTcpNoDelay(true);
                log.info("Подключился клиент: {}:{}", client.getInetAddress().getHostAddress(), client.getPort());
                workers.submit(new ClientSocketTask(client, sessionFactory));
            }
        } catch (Exception e) {
            log.error("Ошибка сервера: {}", e.getMessage());
        } finally {
            workers.shutdown();
        }
    }

    public void stop() {
        running.set(false);
    }
}
