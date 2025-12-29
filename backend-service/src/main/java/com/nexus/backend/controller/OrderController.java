package com.nexus.backend.controller;

import com.nexus.backend.model.ApiResponse;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Simulated order management endpoints.
 */
@RestController
@RequestMapping("/api/orders")
public class OrderController {

    private final ConcurrentHashMap<String, Map<String, Object>> store =
            new ConcurrentHashMap<>(Map.of(
                    "ord-001", Map.of("id", "ord-001", "userId", "u-001", "item", "Laptop",     "amount", 1299.99, "status", "SHIPPED",   "createdAt", "2025-04-01T09:00:00Z"),
                    "ord-002", Map.of("id", "ord-002", "userId", "u-002", "item", "Headphones", "amount",   89.99, "status", "PENDING",   "createdAt", "2025-04-15T14:30:00Z"),
                    "ord-003", Map.of("id", "ord-003", "userId", "u-001", "item", "Monitor",    "amount",  499.00, "status", "DELIVERED", "createdAt", "2025-05-01T11:00:00Z")
            ));

    /** GET /api/orders */
    @GetMapping
    public ResponseEntity<ApiResponse<List<Map<String, Object>>>> listOrders() {
        return ResponseEntity.ok(ApiResponse.ok("Orders retrieved", List.copyOf(store.values())));
    }

    /** GET /api/orders/{id} */
    @GetMapping("/{id}")
    public ResponseEntity<ApiResponse<Map<String, Object>>> getOrder(@PathVariable String id) {
        Map<String, Object> order = store.get(id);
        if (order == null) {
            return ResponseEntity.status(404).body(ApiResponse.notFound("Order not found: " + id));
        }
        return ResponseEntity.ok(ApiResponse.ok("Order retrieved", order));
    }

    /** POST /api/orders */
    @PostMapping
    public ResponseEntity<ApiResponse<Map<String, Object>>> createOrder(
            @RequestBody Map<String, Object> body) {

        String id = "ord-" + UUID.randomUUID().toString().substring(0, 8);
        Map<String, Object> newOrder = Map.of(
                "id",        id,
                "userId",    body.getOrDefault("userId", "unknown"),
                "item",      body.getOrDefault("item", "unknown"),
                "amount",    body.getOrDefault("amount", 0.0),
                "status",    "PENDING",
                "createdAt", Instant.now().toString()
        );
        store.put(id, newOrder);
        return ResponseEntity.status(201).body(ApiResponse.created("Order created", newOrder));
    }

    /** PATCH /api/orders/{id}/status */
    @PatchMapping("/{id}/status")
    public ResponseEntity<ApiResponse<Map<String, Object>>> updateStatus(
            @PathVariable String id,
            @RequestBody Map<String, String> body) {

        Map<String, Object> existing = store.get(id);
        if (existing == null) {
            return ResponseEntity.status(404).body(ApiResponse.notFound("Order not found: " + id));
        }
        String newStatus = body.getOrDefault("status", existing.get("status").toString());
        Map<String, Object> updated = new java.util.HashMap<>(existing);
        updated.put("status", newStatus);
        store.put(id, updated);
        return ResponseEntity.ok(ApiResponse.ok("Order status updated", updated));
    }
}
