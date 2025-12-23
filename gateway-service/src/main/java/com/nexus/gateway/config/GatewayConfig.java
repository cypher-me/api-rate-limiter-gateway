package com.nexus.gateway.config;

import com.nexus.gateway.filter.RateLimitGatewayFilterFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cloud.gateway.route.RouteLocator;
import org.springframework.cloud.gateway.route.builder.RouteLocatorBuilder;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Programmatic route definitions for the Nexus API Gateway.
 *
 * <p>Routes are defined in Java DSL rather than YAML so that the
 * {@link RateLimitGatewayFilterFactory} can be wired with typed configuration.
 * YAML-based route overrides via {@code application.yml} are still supported
 * for simple predicate adjustments.</p>
 *
 * <p>Route table:</p>
 * <pre>
 *  Route ID          Path Pattern          Downstream              Rate-limit
 *  ───────────────── ───────────────────── ─────────────────────── ───────────
 *  auth-route        /api/auth/**          backend-service:8081    10 req/60 s
 *  user-route        /api/users/**         backend-service:8081    60 req/60 s
 *  order-route       /api/orders/**        backend-service:8081    30 req/60 s
 *  data-route        /api/data/**          backend-service:8081    120 req/60 s
 *  public-route      /api/public/**        backend-service:8081    200 req/60 s
 * </pre>
 */
@Configuration
public class GatewayConfig {

    @Value("${gateway.backend.uri:http://localhost:8081}")
    private String backendUri;

    @Bean
    public RouteLocator routes(RouteLocatorBuilder builder,
                               RateLimitGatewayFilterFactory rateLimitFactory) {

        return builder.routes()

                // ------------------------------------------------------------------
                // Authentication endpoints — strict limits to slow brute-force
                // ------------------------------------------------------------------
                .route("auth-route", r -> r
                        .path("/api/auth/**")
                        .filters(f -> f
                                .filter(rateLimitFactory.apply(c -> {
                                    c.setRouteId("auth-route");
                                }))
                                .addRequestHeader("X-Gateway-Route", "auth-route")
                                .stripPrefix(0))
                        .uri(backendUri))

                // ------------------------------------------------------------------
                // User management
                // ------------------------------------------------------------------
                .route("user-route", r -> r
                        .path("/api/users/**")
                        .filters(f -> f
                                .filter(rateLimitFactory.apply(c -> {
                                    c.setRouteId("user-route");
                                }))
                                .addRequestHeader("X-Gateway-Route", "user-route")
                                .stripPrefix(0))
                        .uri(backendUri))

                // ------------------------------------------------------------------
                // Order management
                // ------------------------------------------------------------------
                .route("order-route", r -> r
                        .path("/api/orders/**")
                        .filters(f -> f
                                .filter(rateLimitFactory.apply(c -> {
                                    c.setRouteId("order-route");
                                }))
                                .addRequestHeader("X-Gateway-Route", "order-route")
                                .stripPrefix(0))
                        .uri(backendUri))

                // ------------------------------------------------------------------
                // Data / analytics — highest throughput allowed
                // ------------------------------------------------------------------
                .route("data-route", r -> r
                        .path("/api/data/**")
                        .filters(f -> f
                                .filter(rateLimitFactory.apply(c -> {
                                    c.setRouteId("data-route");
                                }))
                                .addRequestHeader("X-Gateway-Route", "data-route")
                                .stripPrefix(0))
                        .uri(backendUri))

                // ------------------------------------------------------------------
                // Public / unauthenticated endpoints
                // ------------------------------------------------------------------
                .route("public-route", r -> r
                        .path("/api/public/**")
                        .filters(f -> f
                                .filter(rateLimitFactory.apply(c -> {
                                    c.setRouteId("public-route");
                                }))
                                .addRequestHeader("X-Gateway-Route", "public-route")
                                .stripPrefix(0))
                        .uri(backendUri))

                .build();
    }
}
