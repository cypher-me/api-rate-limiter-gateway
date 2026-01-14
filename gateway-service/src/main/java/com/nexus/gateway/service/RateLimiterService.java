package com.nexus.gateway.service;

import com.nexus.gateway.model.RateLimitResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.ReactiveRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Mono;

import java.util.List;

/**
 * Executes the sliding-window rate-limit evaluation against Redis.
 *
 * <p>All counter mutations are performed inside an atomic Lua script
 * ({@code rate_limit.lua}) to eliminate the TOCTOU race that would arise
 * from separate INCR / EXPIRE operations.  A single {@code EVALSHA} round-trip
 * keeps latency minimal.</p>
 *
 * <h3>Lua script contract</h3>
 * <pre>
 *   KEYS[1]  = counter key   (e.g. rl:order-route:user:alice)
 *   ARGV[1]  = limit          (integer)
 *   ARGV[2]  = window seconds (integer)
 *
 *   Returns: {allowed, remaining, ttl}
 *            allowed  = 1 (allow) | 0 (deny)
 *            remaining = requests still available this window
 *            ttl       = seconds until the window resets
 * </pre>
 *
 * <h3>Fail-open policy</h3>
 * <p>When Redis is unreachable the request is <em>allowed</em> rather than
 * rejected.  This is the safer default for most production deployments — a
 * Redis outage should not cascade into a gateway outage.  Override by
 * throwing / returning {@link RateLimitResult#denied} inside the
 * {@code onErrorReturn} if you need fail-closed behaviour.</p>
 */
@Service
public class RateLimiterService {

    private static final Logger log = LoggerFactory.getLogger(RateLimiterService.class);

    private final ReactiveRedisTemplate<String, String> redisTemplate;
    private final DefaultRedisScript<List> slidingWindowScript;

    public RateLimiterService(
            ReactiveRedisTemplate<String, String> redisTemplate,
            DefaultRedisScript<List> slidingWindowScript) {

        this.redisTemplate = redisTemplate;
        this.slidingWindowScript = slidingWindowScript;
    }

    // -------------------------------------------------------------------------
    // Public API
    // -------------------------------------------------------------------------

    /**
     * Evaluates the rate limit for a given Redis key.
     *
     * @param redisKey       the key produced by {@link ClientKeyExtractor}
     * @param limit          maximum requests allowed in the window
     * @param windowSeconds  window duration in seconds
     * @return a {@link Mono} that emits the evaluation result (never errors)
     */
    public Mono<RateLimitResult> evaluate(String redisKey, int limit, int windowSeconds) {
        List<String> keys = List.of(redisKey);
        List<String> args  = List.of(String.valueOf(limit), String.valueOf(windowSeconds));

        return redisTemplate
                .execute(slidingWindowScript, keys, args)
                .next()
                .map(raw -> parseResult(raw, limit))
                .onErrorResume(ex -> {
                    log.warn("Redis unavailable for key '{}', failing open: {}", redisKey, ex.getMessage());
                    return Mono.just(RateLimitResult.failOpen(limit));
                });
    }

    // -------------------------------------------------------------------------
    // Internal helpers
    // -------------------------------------------------------------------------

    @SuppressWarnings("unchecked")
    private RateLimitResult parseResult(Object raw, long limit) {
        if (!(raw instanceof List<?> list) || list.size() < 3) {
            log.warn("Unexpected Lua script return value: {}", raw);
            return RateLimitResult.failOpen(limit);
        }

        long allowed   = toLong(list.get(0));
        long remaining = toLong(list.get(1));
        long ttl       = toLong(list.get(2));

        if (allowed == 1L) {
            return RateLimitResult.allowed(remaining, limit, ttl);
        } else {
            return RateLimitResult.denied(limit, ttl);
        }
    }

    private long toLong(Object value) {
        if (value instanceof Long l)    return l;
        if (value instanceof Integer i) return i.longValue();
        if (value instanceof String s)  {
            try { return Long.parseLong(s); }
            catch (NumberFormatException ignored) { /* fall through */ }
        }
        return 0L;
    }
}
// instanceof refinement
