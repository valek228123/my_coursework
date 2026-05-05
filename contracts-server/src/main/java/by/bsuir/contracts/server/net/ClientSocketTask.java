package by.bsuir.contracts.server.net;

import by.bsuir.contracts.common.json.JsonUtil;
import by.bsuir.contracts.common.protocol.ApiRequest;
import by.bsuir.contracts.common.protocol.ApiResponse;
import by.bsuir.contracts.server.api.RequestProcessingFacade;
import by.bsuir.contracts.server.persistence.HibernateFactory;
import org.hibernate.Session;
import org.hibernate.SessionFactory;
import org.hibernate.Transaction;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.net.Socket;
import java.nio.charset.StandardCharsets;

/**
 * Обработка одного TCP-клиента в отдельном потоке пула.
 */
public class ClientSocketTask implements Runnable {

    private static final Logger log = LoggerFactory.getLogger(ClientSocketTask.class);

    private final Socket socket;
    private final SessionFactory sessionFactory;

    public ClientSocketTask(Socket socket, SessionFactory sessionFactory) {
        this.socket = socket;
        this.sessionFactory = sessionFactory;
    }

    @Override
    public void run() {
        try (Socket s = socket;
             BufferedReader in = new BufferedReader(new InputStreamReader(s.getInputStream(), StandardCharsets.UTF_8));
             BufferedWriter out = new BufferedWriter(new OutputStreamWriter(s.getOutputStream(), StandardCharsets.UTF_8))) {
            String line;
            while ((line = in.readLine()) != null) {
                String trimmed = line.trim();
                if (trimmed.isEmpty()) {
                    continue;
                }
                ApiResponse response = processLine(trimmed);
                out.write(JsonUtil.responseLine(response));
                out.newLine();
                out.flush();
            }
        } catch (Exception e) {
            log.debug("Соединение закрыто: {}", e.getMessage());
        }
    }

    private ApiResponse processLine(String line) {
        ApiRequest req;
        try {
            req = JsonUtil.parseRequest(line);
        } catch (Exception e) {
            return new ApiResponse(null, false, "PARSE", e.getMessage(), null);
        }
        String rid = req.requestId();
        try (Session session = sessionFactory.openSession()) {
            Transaction tx = session.beginTransaction();
            try {
                ApiResponse resp = RequestProcessingFacade.handle(req, session);
                tx.commit();
                return resp;
            } catch (Exception e) {
                tx.rollback();
                log.warn("Ошибка транзакции: {}", e.toString());
                return ApiResponse.fail(rid, "INTERNAL", "Ошибка обработки запроса");
            }
        }
    }
}
