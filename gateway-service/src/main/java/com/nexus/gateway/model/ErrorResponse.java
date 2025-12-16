package com.nexus.gateway.model;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.time.Instant;

/**
 * Standardised JSON error envelope returned for all gateway-level errors.
 *
 * <pre>
 * {
 *   "timestamp": "2025-05-01T12:00:00Z",
 *   "status":    429,
 *   "error":     "Too Many Requests",
 *   "message":   "Rate limit exceeded. Retry after 42 seconds.",
 *   "path":      "/api/orders/123",
 *   "retryAfter": 42
 * }
 * </pre>
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ErrorResponse(
        String timestamp,
        int status,
        String error,
        String message,
        String path,
        Long retryAfter) {

    // -------------------------------------------------------------------------
    // Factory methods
    // -------------------------------------------------------------------------

    public static ErrorResponse rateLimitExceeded(String path, long retryAfterSeconds) {
        return new ErrorResponse(
                Instant.now().toString(),
                429,
                "Too Many Requests",
                "Rate limit exceeded. Retry after %d seconds.".formatted(retryAfterSeconds),
                path,
                retryAfterSeconds);
    }

    public static ErrorResponse badGateway(String path, String detail) {
        return new ErrorResponse(
                Instant.now().toString(),
                502,
                "Bad Gateway",
                detail,
                path,
                null);
    }

    public static ErrorResponse serviceUnavailable(String path) {
        return new ErrorResponse(
                Instant.now().toString(),
                503,
                "Service Unavailable",
                "The upstream service is currently unavailable. Please try again later.",
                path,
                null);
    }
}
