package com.nexus.gateway.filter;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.nexus.gateway.config.RateLimitProperties;
import com.nexus.gateway.model.ErrorResponse;
import com.nexus.gateway.model.RateLimitResult;
import com.nexus.gateway.service.ClientKeyExtractor;
import com.nexus.gateway.service.RateLimiterService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.cloud.gateway.filter.GatewayFilter;
import org.springframework.cloud.gateway.filter.factory.AbstractGatewayFilterFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.server.reactive.ServerHttpResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import java.nio.charset.StandardCharsets;
import java.util.function.Consumer;

/**
 * Spring Cloud Gateway filter factory that applies per-client rate limiting.
 *
 * <p>Registered with the gateway as {@code RateLimit} so routes can reference
 * it in YAML as {@code - RateLimit} or wire it programmatically via
 * {@link com.nexus.gateway.config.GatewayConfig}.</p>
 *
 * <h3>Execution order</h3>
 * <ol>
 *   <li>Extract the client key via {@link ClientKeyExtractor}.</li>
 *   <li>Look up effective limit and window from {@link RateLimitProperties}.</li>
 *   <li>Evaluate the sliding-window counter in Redis via
 *       {@link RateLimiterService}.</li>
 *   <li>If allowed: add rate-limit response headers and continue the filter
 *       chain.</li>
 *   <li>If denied: short-circuit with {@code 429 Too Many Requests} and a
 *       JSON error body.</li>
 * </ol>
 *
 * <h3>Response headers set on every allowed request</h3>
 * <pre>
 *   X-RateLimit-Limit      – configured limit for this window
 *   X-RateLimit-Remaining  – remaining requests in this window
 *   X-RateLimit-Reset      – seconds until the window resets
 * </pre>
 */
@Component
public class RateLimitGatewayFilterFactory
        extends AbstractGatewayFilterFactory<RateLimitGatewayFilterFactory.Config> {

    private static final Logger log = LoggerFactory.getLogger(RateLimitGatewayFilterFactory.class);

    // Standard rate-limit response headers (RFC 6585 / IETF draft)
    static final String HEADER_LIMIT     = "X-RateLimit-Limit";
    static final String HEADER_REMAINING = "X-RateLimit-Remaining";
    static final String HEADER_RESET     = "X-RateLimit-Reset";

    private final RateLimiterService   rateLimiterService;
    private final ClientKeyExtractor   keyExtractor;
    private final RateLimitProperties  properties;
    private final ObjectMapper         objectMapper;

    public RateLimitGatewayFilterFactory(
            RateLimiterService  rateLimiterService,
            ClientKeyExtractor  keyExtractor,
            RateLimitProperties properties,
            ObjectMapper        objectMapper) {

        super(Config.class);
        this.rateLimiterService = rateLimiterService;
        this.keyExtractor       = keyExtractor;
        this.properties         = properties;
        this.objectMapper       = objectMapper;
    }

    // -------------------------------------------------------------------------
    // Filter creation
    // -------------------------------------------------------------------------

    @Override
    public GatewayFilter apply(Config config) {
        return (exchange, chain) -> {

            String routeId = config.getRouteId();
            String redisKey = keyExtractor.extract(exchange, routeId);

            int limit  = properties.limitFor(routeId);
            int window = properties.windowFor(routeId);

            log.debug("Rate-limit check | route={} key={} limit={} window={}s",
                    routeId, redisKey, limit, window);

            return rateLimiterService.evaluate(redisKey, limit, window)
                    .flatMap(result -> {
                        if (result.allowed()) {
                            return handleAllowed(exchange, chain, result);
                        } else {
                            return handleDenied(exchange, result);
                        }
                    });
        };
    }

    // -------------------------------------------------------------------------
    // Allowed path
    // -------------------------------------------------------------------------

    private Mono<Void> handleAllowed(
            ServerWebExchange exchange,
            org.springframework.cloud.gateway.filter.GatewayFilterChain chain,
            RateLimitResult result) {

        exchange.getResponse().getHeaders().set(HEADER_LIMIT,     String.valueOf(result.limit()));
        exchange.getResponse().getHeaders().set(HEADER_REMAINING, String.valueOf(result.remaining()));
        exchange.getResponse().getHeaders().set(HEADER_RESET,     String.valueOf(result.resetAfterSeconds()));

        return chain.filter(exchange);
    }

    // -------------------------------------------------------------------------
    // Denied path
    // -------------------------------------------------------------------------

    private Mono<Void> handleDenied(ServerWebExchange exchange, RateLimitResult result) {
        ServerHttpResponse response = exchange.getResponse();

        response.setStatusCode(HttpStatus.TOO_MANY_REQUESTS);
        response.getHeaders().setContentType(MediaType.APPLICATION_JSON);
        response.getHeaders().set("Retry-After", String.valueOf(result.resetAfterSeconds()));
        response.getHeaders().set(HEADER_LIMIT,     String.valueOf(result.limit()));
        response.getHeaders().set(HEADER_REMAINING, "0");
        response.getHeaders().set(HEADER_RESET,     String.valueOf(result.resetAfterSeconds()));

        String path = exchange.getRequest().getPath().value();
        ErrorResponse body = ErrorResponse.rateLimitExceeded(path, result.resetAfterSeconds());

        log.warn("Rate limit exceeded | path={} retryAfter={}s", path, result.resetAfterSeconds());

        byte[] bytes = serializeBody(body);
        org.springframework.core.io.buffer.DataBuffer buffer =
                response.bufferFactory().wrap(bytes);

        return response.writeWith(Mono.just(buffer));
    }

    private byte[] serializeBody(ErrorResponse body) {
        try {
            return objectMapper.writeValueAsBytes(body);
        } catch (JsonProcessingException ex) {
            log.error("Failed to serialize error response", ex);
            return "{\"error\":\"Too Many Requests\"}".getBytes(StandardCharsets.UTF_8);
        }
    }

    // -------------------------------------------------------------------------
    // Config
    // -------------------------------------------------------------------------

    /** Per-filter configuration populated at route-wiring time. */
    public static class Config {

        /** The Spring Cloud Gateway route ID this filter is attached to. */
        private String routeId = "default";

        public String getRouteId() { return routeId; }
        public void setRouteId(String routeId) { this.routeId = routeId; }
    }

    // -------------------------------------------------------------------------
    // Factory helper for programmatic wiring
    // -------------------------------------------------------------------------

    /**
     * Convenience method for programmatic route DSL usage:
     * <pre>
     *   .filter(rateLimitFactory.apply(c -> c.setRouteId("my-route")))
     * </pre>
     */
    public GatewayFilter apply(Consumer<Config> configurer) {
        Config config = new Config();
        configurer.accept(config);
        return apply(config);
    }
}
