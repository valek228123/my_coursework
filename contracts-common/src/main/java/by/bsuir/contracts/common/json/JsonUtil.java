package by.bsuir.contracts.common.json;

import by.bsuir.contracts.common.protocol.ApiRequest;
import by.bsuir.contracts.common.protocol.ApiResponse;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;

public final class JsonUtil {
    private static final ObjectMapper MAPPER = new ObjectMapper()
            .setSerializationInclusion(JsonInclude.Include.ALWAYS)
            .registerModule(new JavaTimeModule())
            .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS)
            .findAndRegisterModules();

    private JsonUtil() {
    }

    public static ObjectMapper mapper() {
        return MAPPER;
    }

    public static String toJson(Object o) {
        try {
            return MAPPER.writeValueAsString(o);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    public static ApiRequest parseRequest(String line) {
        try {
            return MAPPER.readValue(line, ApiRequest.class);
        } catch (Exception e) {
            throw new IllegalArgumentException("Некорректный JSON запроса", e);
        }
    }

    public static String responseLine(ApiResponse response) {
        return toJson(response);
    }

    public static ApiResponse parseResponse(String line) {
        try {
            return MAPPER.readValue(line, ApiResponse.class);
        } catch (Exception e) {
            throw new IllegalStateException("Некорректный JSON ответа", e);
        }
    }

    public static JsonNode toNode(Object o) {
        return MAPPER.valueToTree(o);
    }

    public static <T> T treeToValue(JsonNode node, Class<T> type) {
        try {
            return MAPPER.treeToValue(node, type);
        } catch (Exception e) {
            throw new IllegalArgumentException(e);
        }
    }
}
