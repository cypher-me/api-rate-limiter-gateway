package com.nexus.backend.controller;

import com.nexus.backend.model.ApiResponse;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Simulated user management endpoints.
 */
@RestController
@RequestMapping("/api/users")
public class UserController {

    /** In-memory store keyed by user ID. */
    private final ConcurrentHashMap<String, Map<String, Object>> store =
            new ConcurrentHashMap<>(Map.of(
                    "u-001", Map.of("id", "u-001", "username", "alice",  "email", "alice@example.com",  "role", "ADMIN"),
                    "u-002", Map.of("id", "u-002", "username", "bob",    "email", "bob@example.com",    "role", "USER"),
                    "u-003", Map.of("id", "u-003", "username", "carol",  "email", "carol@example.com",  "role", "USER")
            ));

    /** GET /api/users */
    @GetMapping
    public ResponseEntity<ApiResponse<List<Map<String, Object>>>> listUsers() {
        return ResponseEntity.ok(ApiResponse.ok("Users retrieved", List.copyOf(store.values())));
    }

    /** GET /api/users/{id} */
    @GetMapping("/{id}")
    public ResponseEntity<ApiResponse<Map<String, Object>>> getUser(@PathVariable String id) {
        Map<String, Object> user = store.get(id);
        if (user == null) {
            return ResponseEntity.status(404).body(ApiResponse.notFound("User not found: " + id));
        }
        return ResponseEntity.ok(ApiResponse.ok("User retrieved", user));
    }

    /** POST /api/users */
    @PostMapping
    public ResponseEntity<ApiResponse<Map<String, Object>>> createUser(
            @RequestBody Map<String, String> body) {

        String id = "u-" + UUID.randomUUID().toString().substring(0, 8);
        Map<String, Object> newUser = Map.of(
                "id",       id,
                "username", body.getOrDefault("username", "unnamed"),
                "email",    body.getOrDefault("email", ""),
                "role",     "USER"
        );
        store.put(id, newUser);
        return ResponseEntity.status(201).body(ApiResponse.created("User created", newUser));
    }

    /** DELETE /api/users/{id} */
    @DeleteMapping("/{id}")
    public ResponseEntity<ApiResponse<Void>> deleteUser(@PathVariable String id) {
        if (store.remove(id) == null) {
            return ResponseEntity.status(404).body(ApiResponse.notFound("User not found: " + id));
        }
        return ResponseEntity.ok(ApiResponse.ok("User deleted", null));
    }
}
