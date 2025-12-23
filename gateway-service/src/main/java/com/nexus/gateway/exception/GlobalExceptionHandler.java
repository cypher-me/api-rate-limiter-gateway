package com.nexus.gateway.exception;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.nexus.gateway.model.ErrorResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.web.reactive.error.ErrorWebExceptionHandler;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.lang.NonNull;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import java.net.ConnectException;

/**
 * Gateway-wide exception handler.
 *
 * <p>Intercepts unhandled exceptions from the gateway pipeline and converts
 * them into a consistent JSON {@link ErrorResponse}.  Ordered at {@code -1}
 * to run before Spring Boot's default {@code DefaultErrorWebExceptionHandler}
 * (which is at {@code -2}).</p>
 */
@Component
@Order(-1)
public class GlobalExceptionHandler implements ErrorWebExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    private final ObjectMapper objectMapper;

    public GlobalExceptionHandler(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    @Override
    @NonNull
    public Mono<Void> handle(@NonNull ServerWebExchange exchange, @NonNull Throwable ex) {
        String path = exchange.getRequest().getPath().value();

        if (ex instanceof ResponseStatusException rse) {
            return writeError(exchange, rse.getStatusCode().value(),
                    rse.getReason() != null ? rse.getReason() : ex.getMessage(), path, null);
        }

        if (ex instanceof ConnectException) {
            log.error("Upstream connection refused for path {}: {}", path, ex.getMessage());
            return writeError(exchange, 502, "Upstream service connection refused", path, null);
        }

        log.error("Unhandled gateway exception for path {}", path, ex);
        return writeError(exchange, 500, "An internal gateway error occurred", path, null);
    }

    // -------------------------------------------------------------------------
    // Internal helpers
    // -------------------------------------------------------------------------

    private Mono<Void> writeError(ServerWebExchange exchange,
                                   int status,
                                   String message,
                                   String path,
                                   Long retryAfter) {

        ErrorResponse body = new ErrorResponse(
                java.time.Instant.now().toString(),
                status,
                HttpStatus.resolve(status) != null
                        ? HttpStatus.resolve(status).getReasonPhrase()
                        : "Error",
                message,
                path,
                retryAfter);

        exchange.getResponse().setStatusCode(HttpStatus.resolve(status));
        exchange.getResponse().getHeaders().setContentType(MediaType.APPLICATION_JSON);

        byte[] bytes;
        try {
            bytes = objectMapper.writeValueAsBytes(body);
        } catch (JsonProcessingException e) {
            bytes = "{\"error\":\"Internal Server Error\"}".getBytes();
        }

        var buffer = exchange.getResponse().bufferFactory().wrap(bytes);
        return exchange.getResponse().writeWith(Mono.just(buffer));
    }
}
