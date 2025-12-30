package com.nexus.backend.controller;

import com.nexus.backend.model.ApiResponse;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.util.Map;

/**
 * Unauthenticated public endpoints.
 */
@RestController
@RequestMapping("/api/public")
public class PublicController {

    /** GET /api/public/health */
    @GetMapping("/health")
    public ResponseEntity<ApiResponse<Map<String, Object>>> health() {
        return ResponseEntity.ok(ApiResponse.ok("Service is healthy", Map.of(
                "status",    "UP",
                "timestamp", Instant.now().toString(),
                "service",   "nexus-backend"
        )));
    }

    /** GET /api/public/info */
    @GetMapping("/info")
    public ResponseEntity<ApiResponse<Map<String, String>>> info() {
        return ResponseEntity.ok(ApiResponse.ok("Service info", Map.of(
                "name",    "Nexus Backend Service",
                "version", "1.0.0",
                "docs",    "https://docs.nexus.internal/api"
        )));
    }
}
