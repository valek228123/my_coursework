package by.bsuir.contracts.server.handler;

import by.bsuir.contracts.common.ActionType;
import by.bsuir.contracts.server.api.RequestProcessingFacade;
import by.bsuir.contracts.common.protocol.ApiRequest;
import by.bsuir.contracts.common.protocol.ApiResponse;
import org.hibernate.Session;

import java.util.function.BiFunction;

/**
 * Фабрика обработчиков (паттерн Factory Method) — единая точка делегирования.
 */
public final class RequestHandlerFactory {

    private RequestHandlerFactory() {
    }

    private static final BiFunction<ApiRequest, Session, ApiResponse> DELEGATE = RequestProcessingFacade::handle;

    public static BiFunction<ApiRequest, Session, ApiResponse> forAction(ActionType type) {
        if (type == null) {
            throw new IllegalArgumentException("action");
        }
        return DELEGATE;
    }
}
