package by.bsuir.contracts.common.protocol;

import by.bsuir.contracts.common.ActionType;
import com.fasterxml.jackson.databind.JsonNode;

public record ApiRequest(
        String requestId,
        ActionType action,
        String sessionToken,
        JsonNode body
) {
}
