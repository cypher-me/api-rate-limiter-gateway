package com.nexus.backend.controller;

import com.nexus.backend.model.ApiResponse;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;
import java.util.UUID;

/**
 * Simulated authentication endpoints.
 *
 * <p>These are intentionally backed by in-memory stubs — the purpose of this
 * service is to validate gateway routing and rate limiting, not to implement
 * real authentication logic.</p>
 */
@RestController
@RequestMapping("/api/auth")
public class AuthController {

    /**
     * Simulates a login and returns a placeholder JWT.
     *
     * <p>POST /api/auth/login</p>
     *
     * @param body JSON with {@code username} and {@code password} fields
     * @return 200 with a fake token
     */
    @PostMapping("/login")
    public ResponseEntity<ApiResponse<Map<String, Object>>> login(
            @RequestBody Map<String, String> body) {

        String username = body.getOrDefault("username", "anonymous");

        Map<String, Object> payload = Map.of(
                "token",     "eyJhbGciOiJIUzI1NiJ9.stub." + UUID.randomUUID(),
                "expiresIn", 3600,
                "tokenType", "Bearer",
                "username",  username
        );

        return ResponseEntity.ok(ApiResponse.ok("Login successful", payload));
    }

    /**
     * Simulates token refresh.
     *
     * <p>POST /api/auth/refresh</p>
     */
    @PostMapping("/refresh")
    public ResponseEntity<ApiResponse<Map<String, Object>>> refresh(
            @RequestBody Map<String, String> body) {

        Map<String, Object> payload = Map.of(
                "token",     "eyJhbGciOiJIUzI1NiJ9.refreshed." + UUID.randomUUID(),
                "expiresIn", 3600,
                "tokenType", "Bearer"
        );

        return ResponseEntity.ok(ApiResponse.ok("Token refreshed", payload));
    }

    /**
     * Simulates logout (stateless — just confirms receipt).
     *
     * <p>POST /api/auth/logout</p>
     */
    @PostMapping("/logout")
    public ResponseEntity<ApiResponse<Void>> logout() {
        return ResponseEntity.ok(ApiResponse.ok("Logged out successfully", null));
    }
}
