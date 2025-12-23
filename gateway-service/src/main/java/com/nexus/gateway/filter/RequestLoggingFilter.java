package com.nexus.gateway.filter;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.core.Ordered;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import java.time.Instant;

/**
 * Global gateway filter that logs request entry and exit for every route.
 *
 * <p>Runs at {@link Ordered#HIGHEST_PRECEDENCE} + 10 so it wraps all other
 * filters but remains behind any potential authentication pre-processor.</p>
 *
 * <p>Logged fields:</p>
 * <pre>
 *   → [METHOD] /path  (remote-ip)
 *   ← [METHOD] /path  status=200  latency=14ms
 * </pre>
 */
@Component
public class RequestLoggingFilter implements GlobalFilter, Ordered {

    private static final Logger log = LoggerFactory.getLogger(RequestLoggingFilter.class);

    @Override
    public int getOrder() {
        return Ordered.HIGHEST_PRECEDENCE + 10;
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        ServerHttpRequest request = exchange.getRequest();
        String method = request.getMethod().name();
        String path   = request.getPath().value();
        String remote = resolveRemoteAddress(exchange);
        long   start  = Instant.now().toEpochMilli();

        log.info("→ {} {} ({})", method, path, remote);

        return chain.filter(exchange)
                .doFinally(signal -> {
                    long latency = Instant.now().toEpochMilli() - start;
                    int  status  = exchange.getResponse().getStatusCode() != null
                            ? exchange.getResponse().getStatusCode().value()
                            : 0;
                    log.info("← {} {} status={} latency={}ms", method, path, status, latency);
                });
    }

    private String resolveRemoteAddress(ServerWebExchange exchange) {
        String forwarded = exchange.getRequest().getHeaders().getFirst("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            return forwarded.split(",")[0].trim();
        }
        var addr = exchange.getRequest().getRemoteAddress();
        return addr != null ? addr.getHostString() : "unknown";
    }
}
