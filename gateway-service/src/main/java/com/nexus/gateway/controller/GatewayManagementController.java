package com.nexus.gateway.controller;

import com.nexus.gateway.config.RateLimitProperties;
import org.springframework.data.redis.core.ReactiveRedisTemplate;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import reactor.core.publisher.Mono;

import java.util.Map;

/**
 * Internal management REST API for the gateway.
 *
 * <p>These endpoints are intended for operations teams and should be protected
 * by network policy (e.g., internal VPC only) or an additional auth filter
 * in production deployments.</p>
 *
 * <h3>Endpoints</h3>
 * <pre>
 *   GET  /gateway/config              – current rate-limit configuration
 *   GET  /gateway/status/{key}        – Redis counter info for a key
 *   DELETE /gateway/limits/{key}      – reset / delete a specific rate-limit key
 *   DELETE /gateway/limits            – flush ALL rate-limit keys (use with caution)
 * </pre>
 */
@RestController
@RequestMapping("/gateway")
public class GatewayManagementController {

    private final RateLimitProperties           properties;
    private final ReactiveRedisTemplate<String, String> redisTemplate;

    public GatewayManagementController(
            RateLimitProperties properties,
            ReactiveRedisTemplate<String, String> redisTemplate) {

        this.properties    = properties;
        this.redisTemplate = redisTemplate;
    }

    // -------------------------------------------------------------------------
    // Config introspection
    // -------------------------------------------------------------------------

    /**
     * Returns the active rate-limit configuration.
     *
     * <p>Useful for verifying that externalized config has been loaded
     * correctly without restarting the service.</p>
     *
     * @return 200 with a JSON representation of the effective config
     */
    @GetMapping("/config")
    public ResponseEntity<Map<String, Object>> getConfig() {
        Map<String, Object> config = Map.of(
                "keyStrategy",           properties.getKeyStrategy().name(),
                "defaultLimit",          properties.getDefaultLimit(),
                "defaultWindowSeconds",  properties.getDefaultWindowSeconds(),
                "routeOverrides",        properties.getRoutes()
        );
        return ResponseEntity.ok(config);
    }

    // -------------------------------------------------------------------------
    // Key inspection
    // -------------------------------------------------------------------------

    /**
     * Returns the current counter value and TTL for a specific Redis key.
     *
     * <p>The {@code key} path variable should be URL-encoded.  Example:</p>
     * <pre>GET /gateway/status/rl%3Aorder-route%3Auser%3Aalice</pre>
     *
     * @param key the Redis rate-limit key (URL-encoded)
     * @return 200 with {@code {key, count, ttlSeconds}} or 404 if not found
     */
    @GetMapping("/status/{key}")
    public Mono<ResponseEntity<Map<String, Object>>> getKeyStatus(
            @PathVariable String key) {

        return redisTemplate.opsForValue().get(key)
                .flatMap(count ->
                        redisTemplate.getExpire(key)
                                .map(ttl -> ResponseEntity.ok(Map.<String, Object>of(
                                        "key",        key,
                                        "count",      count,
                                        "ttlSeconds", ttl.toSeconds()
                                )))
                )
                .defaultIfEmpty(ResponseEntity.notFound().build());
    }

    // -------------------------------------------------------------------------
    // Key management
    // -------------------------------------------------------------------------

    /**
     * Deletes a specific rate-limit key, effectively resetting that client's
     * counter for the current window.
     *
     * @param key the Redis key to delete (URL-encoded)
     * @return 200 with a confirmation message, or 404 if the key did not exist
     */
    @DeleteMapping("/limits/{key}")
    public Mono<ResponseEntity<Map<String, Object>>> resetKey(
            @PathVariable String key) {

        return redisTemplate.delete(key)
                .map(deleted -> {
                    if (deleted > 0) {
                        return ResponseEntity.ok(Map.<String, Object>of(
                                "message", "Key deleted successfully",
                                "key",     key
                        ));
                    } else {
                        return ResponseEntity.<Map<String, Object>>notFound().build();
                    }
                });
    }

    /**
     * Scans and deletes all rate-limit keys (keys matching {@code rl:*}).
     *
     * <p><strong>Warning:</strong> This will reset rate limits for ALL clients
     * across ALL routes.  Use only during maintenance windows.</p>
     *
     * @return 200 with the count of deleted keys
     */
    @DeleteMapping("/limits")
    public Mono<ResponseEntity<Map<String, Object>>> resetAllKeys() {
        return redisTemplate.keys("rl:*")
                .collectList()
                .flatMap(keys -> {
                    if (keys.isEmpty()) {
                        return Mono.just(ResponseEntity.ok(Map.<String, Object>of(
                                "message", "No rate-limit keys found",
                                "deleted", 0
                        )));
                    }
                    return redisTemplate.delete(keys.toArray(new String[0]))
                            .map(count -> ResponseEntity.ok(Map.<String, Object>of(
                                    "message", "All rate-limit keys cleared",
                                    "deleted", count
                            )));
                });
    }
}
// 404 clarification
