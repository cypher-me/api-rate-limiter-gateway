package com.nexus.gateway.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.HashMap;
import java.util.Map;

/**
 * Externalized configuration for rate limiting behaviour.
 *
 * <p>All properties are prefixed with {@code rate-limit} in {@code application.yml}.
 * Per-route overrides are resolved by route ID at filter evaluation time.</p>
 *
 * <pre>
 * rate-limit:
 *   default-limit: 100
 *   default-window-seconds: 60
 *   key-strategy: USER_ID   # USER_ID | IP | API_KEY
 *   routes:
 *     auth-route:
 *       limit: 10
 *       window-seconds: 60
 * </pre>
 */
@ConfigurationProperties(prefix = "rate-limit")
public class RateLimitProperties {

    /** Maximum requests allowed per window for routes without an override. */
    private int defaultLimit = 100;

    /** Sliding window duration in seconds for routes without an override. */
    private int defaultWindowSeconds = 60;

    /**
     * Strategy used to derive a unique client key from an incoming request.
     * <ul>
     *   <li>{@code USER_ID}  – extracted from JWT {@code sub} claim (recommended)</li>
     *   <li>{@code IP}       – remote IP address (fallback when unauthenticated)</li>
     *   <li>{@code API_KEY}  – value of the {@code X-Api-Key} header</li>
     * </ul>
     */
    private KeyStrategy keyStrategy = KeyStrategy.USER_ID;

    /** Per-route overrides keyed by Spring Cloud Gateway route ID. */
    private Map<String, RouteLimit> routes = new HashMap<>();

    // -------------------------------------------------------------------------
    // Nested types
    // -------------------------------------------------------------------------

    public enum KeyStrategy {
        USER_ID, IP, API_KEY
    }

    /** Per-route rate-limit configuration. */
    public static class RouteLimit {
        private int limit;
        private int windowSeconds;

        public int getLimit() { return limit; }
        public void setLimit(int limit) { this.limit = limit; }

        public int getWindowSeconds() { return windowSeconds; }
        public void setWindowSeconds(int windowSeconds) { this.windowSeconds = windowSeconds; }
    }

    // -------------------------------------------------------------------------
    // Accessors
    // -------------------------------------------------------------------------

    public int getDefaultLimit() { return defaultLimit; }
    public void setDefaultLimit(int defaultLimit) { this.defaultLimit = defaultLimit; }

    public int getDefaultWindowSeconds() { return defaultWindowSeconds; }
    public void setDefaultWindowSeconds(int defaultWindowSeconds) {
        this.defaultWindowSeconds = defaultWindowSeconds;
    }

    public KeyStrategy getKeyStrategy() { return keyStrategy; }
    public void setKeyStrategy(KeyStrategy keyStrategy) { this.keyStrategy = keyStrategy; }

    public Map<String, RouteLimit> getRoutes() { return routes; }
    public void setRoutes(Map<String, RouteLimit> routes) { this.routes = routes; }

    /**
     * Returns the effective limit for the given route, falling back to the default.
     */
    public int limitFor(String routeId) {
        RouteLimit override = routes.get(routeId);
        return (override != null) ? override.getLimit() : defaultLimit;
    }

    /**
     * Returns the effective window in seconds for the given route.
     */
    public int windowFor(String routeId) {
        RouteLimit override = routes.get(routeId);
        return (override != null) ? override.getWindowSeconds() : defaultWindowSeconds;
    }
}
