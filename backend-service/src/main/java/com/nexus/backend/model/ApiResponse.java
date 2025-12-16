package com.nexus.backend.model;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.time.Instant;

/**
 * Generic JSON response envelope for all backend endpoints.
 *
 * @param <T> the payload type
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ApiResponse<T>(
        String timestamp,
        int    status,
        String message,
        T      data) {

    public static <T> ApiResponse<T> ok(String message, T data) {
        return new ApiResponse<>(Instant.now().toString(), 200, message, data);
    }

    public static <T> ApiResponse<T> created(String message, T data) {
        return new ApiResponse<>(Instant.now().toString(), 201, message, data);
    }

    public static <T> ApiResponse<T> notFound(String message) {
        return new ApiResponse<>(Instant.now().toString(), 404, message, null);
    }
}
