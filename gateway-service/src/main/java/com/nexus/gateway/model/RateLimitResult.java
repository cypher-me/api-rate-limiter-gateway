package com.nexus.gateway.model;

/**
 * Immutable result of a single rate-limit evaluation.
 *
 * <p>Produced by {@link com.nexus.gateway.service.RateLimiterService} after
 * executing the sliding-window Lua script against Redis.  Consumed by
 * {@link com.nexus.gateway.filter.RateLimitGatewayFilterFactory} to decide
 * whether to forward or reject the request.</p>
 *
 * @param allowed     {@code true} if the request is within the allowed quota.
 * @param remaining   How many requests the client can still make in this window.
 * @param limit       The configured maximum for this window.
 * @param resetAfterSeconds Seconds until the current window expires and the
 *                    counter resets.  Used for the {@code Retry-After} header.
 */
public record RateLimitResult(
        boolean allowed,
        long remaining,
        long limit,
        long resetAfterSeconds) {

    // -------------------------------------------------------------------------
    // Factory helpers
    // -------------------------------------------------------------------------

    /**
     * Creates an "allowed" result from raw Redis script output.
     */
    public static RateLimitResult allowed(long remaining, long limit, long resetAfterSeconds) {
        return new RateLimitResult(true, remaining, limit, resetAfterSeconds);
    }

    /**
     * Creates a "denied" result when the limit has been exceeded.
     */
    public static RateLimitResult denied(long limit, long resetAfterSeconds) {
        return new RateLimitResult(false, 0L, limit, resetAfterSeconds);
    }

    /**
     * Fail-open result used when Redis is unreachable.
     *
     * <p>Returning {@code allowed = true} with zero metadata ensures the
     * gateway does not become a single point of failure when the Redis
     * instance is temporarily unavailable.</p>
     */
    public static RateLimitResult failOpen(long limit) {
        return new RateLimitResult(true, limit, limit, 0L);
    }
}
