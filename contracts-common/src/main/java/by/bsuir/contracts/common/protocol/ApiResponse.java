package by.bsuir.contracts.common.protocol;

import com.fasterxml.jackson.databind.JsonNode;

public record ApiResponse(
        String requestId,
        boolean ok,
        String errorCode,
        String errorMessage,
        JsonNode body
) {
    public static ApiResponse ok(String requestId, JsonNode body) {
        return new ApiResponse(requestId, true, null, null, body);
    }

    public static ApiResponse fail(String requestId, String code, String message) {
        return new ApiResponse(requestId, false, code, message, null);
    }
}
