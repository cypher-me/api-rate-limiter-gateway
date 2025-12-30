package com.nexus.backend.controller;

import com.nexus.backend.model.ApiResponse;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * Simulated analytics / data endpoints.
 */
@RestController
@RequestMapping("/api/data")
public class DataController {

    /** GET /api/data/summary */
    @GetMapping("/summary")
    public ResponseEntity<ApiResponse<Map<String, Object>>> getSummary() {
        Map<String, Object> summary = Map.of(
                "totalUsers",   3,
                "totalOrders",  3,
                "totalRevenue", 1888.98,
                "pendingOrders", 1,
                "shippedOrders", 1,
                "deliveredOrders", 1
        );
        return ResponseEntity.ok(ApiResponse.ok("Summary retrieved", summary));
    }

    /** GET /api/data/metrics */
    @GetMapping("/metrics")
    public ResponseEntity<ApiResponse<List<Map<String, Object>>>> getMetrics() {
        List<Map<String, Object>> metrics = List.of(
                Map.of("month", "2025-03", "orders", 45,  "revenue", 12450.00),
                Map.of("month", "2025-04", "orders", 62,  "revenue", 18900.50),
                Map.of("month", "2025-05", "orders", 38,  "revenue",  9200.00)
        );
        return ResponseEntity.ok(ApiResponse.ok("Metrics retrieved", metrics));
    }
}
