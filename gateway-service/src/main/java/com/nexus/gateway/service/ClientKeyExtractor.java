package com.nexus.gateway.service;

import com.nexus.gateway.config.RateLimitProperties;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;

import javax.crypto.SecretKey;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Optional;

/**
 * Derives a stable, unique client key from an incoming HTTP request.
 *
 * <p>The extraction strategy is governed by
 * {@link RateLimitProperties.KeyStrategy}:</p>
 * <ul>
 *   <li>{@code USER_ID}  – JWT {@code sub} claim from the {@code Authorization: Bearer …}
 *       header, with IP as fallback when the token is absent or invalid.</li>
 *   <li>{@code IP}       – Remote IP address, respecting {@code X-Forwarded-For}
 *       for reverse-proxy deployments.</li>
 *   <li>{@code API_KEY}  – Value of the {@code X-Api-Key} header.</li>
 * </ul>
 *
 * <p>The returned key is prefixed with the route ID so that counters remain
 * isolated per route: {@code rl:{routeId}:{clientIdentifier}}.</p>
 */
@Component
public class ClientKeyExtractor {

    private static final Logger log = LoggerFactory.getLogger(ClientKeyExtractor.class);
    private static final String BEARER_PREFIX = "Bearer ";
    private static final String RATE_LIMIT_KEY_PREFIX = "rl";

    private final RateLimitProperties properties;
    private final SecretKey jwtSigningKey;

    public ClientKeyExtractor(
            RateLimitProperties properties,
            @Value("${gateway.jwt.secret:default-secret-key-must-be-changed-in-production}") String jwtSecret) {

        this.properties = properties;
        this.jwtSigningKey = Keys.hmacShaKeyFor(
                jwtSecret.getBytes(StandardCharsets.UTF_8));
    }

    // -------------------------------------------------------------------------
    // Public API
    // -------------------------------------------------------------------------

    /**
     * Extracts the rate-limit Redis key for the given exchange and route.
     *
     * @param exchange the current server web exchange
     * @param routeId  the Spring Cloud Gateway route ID
     * @return a key of the form {@code rl:{routeId}:{clientId}}
     */
    public String extract(ServerWebExchange exchange, String routeId) {
        String clientId = switch (properties.getKeyStrategy()) {
            case USER_ID  -> extractUserId(exchange).orElseGet(() -> extractIp(exchange));
            case IP       -> extractIp(exchange);
            case API_KEY  -> extractApiKey(exchange).orElseGet(() -> extractIp(exchange));
        };

        return "%s:%s:%s".formatted(RATE_LIMIT_KEY_PREFIX, routeId, clientId);
    }

    // -------------------------------------------------------------------------
    // Strategy implementations
    // -------------------------------------------------------------------------

    private Optional<String> extractUserId(ServerWebExchange exchange) {
        String authHeader = exchange.getRequest().getHeaders().getFirst(HttpHeaders.AUTHORIZATION);

        if (authHeader == null || !authHeader.startsWith(BEARER_PREFIX)) {
            return Optional.empty();
        }

        String token = authHeader.substring(BEARER_PREFIX.length());

        try {
            Claims claims = Jwts.parser()
                    .verifyWith(jwtSigningKey)
                    .build()
                    .parseSignedClaims(token)
                    .getPayload();

            String subject = claims.getSubject();
            if (subject == null || subject.isBlank()) {
                return Optional.empty();
            }

            return Optional.of("user:" + subject);

        } catch (JwtException ex) {
            log.debug("JWT parse failed, falling back to IP key extraction: {}", ex.getMessage());
            return Optional.empty();
        }
    }

    private String extractIp(ServerWebExchange exchange) {
        ServerHttpRequest request = exchange.getRequest();

        // Honour X-Forwarded-For when running behind a load balancer
        String forwarded = request.getHeaders().getFirst("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            // Take the leftmost IP — it is the true originating client
            return "ip:" + forwarded.split(",")[0].trim();
        }

        return Optional.ofNullable(request.getRemoteAddress())
                .map(InetSocketAddress::getHostString)
                .map(ip -> "ip:" + ip)
                .orElse("ip:unknown");
    }

    private Optional<String> extractApiKey(ServerWebExchange exchange) {
        String apiKey = exchange.getRequest().getHeaders().getFirst("X-Api-Key");
        if (apiKey == null || apiKey.isBlank()) {
            return Optional.empty();
        }
        return Optional.of("apikey:" + apiKey);
    }
}
