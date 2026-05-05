package by.bsuir.contracts.client.net;

import by.bsuir.contracts.common.json.JsonUtil;
import by.bsuir.contracts.common.protocol.ApiRequest;
import by.bsuir.contracts.common.protocol.ApiResponse;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.net.Socket;
import java.nio.charset.StandardCharsets;

/**
 * TCP-клиент: одна строка = один JSON-запрос/ответ (синхронизация на соединении).
 */
public final class TcpJsonClient implements AutoCloseable {

    private final Socket socket;
    private final BufferedReader in;
    private final BufferedWriter out;

    public TcpJsonClient(String host, int port) throws IOException {
        this.socket = new Socket(host, port);
        this.in = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
        this.out = new BufferedWriter(new OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8));
        this.socket.setTcpNoDelay(true);
    }

    public synchronized ApiResponse transact(ApiRequest request) throws IOException {
        out.write(JsonUtil.toJson(request));
        out.newLine();
        out.flush();
        String line = in.readLine();
        if (line == null) {
            throw new IOException("Сервер закрыл соединение");
        }
        return JsonUtil.parseResponse(line);
    }

    @Override
    public void close() throws IOException {
        socket.close();
    }
}
