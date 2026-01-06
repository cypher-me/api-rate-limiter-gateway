package com.nexus.gateway;

import com.nexus.gateway.config.RateLimitProperties;
import com.nexus.gateway.service.ClientKeyExtractor;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.util.Date;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("ClientKeyExtractor")
class ClientKeyExtractorTest {

    private static final String JWT_SECRET = "test-secret-key-must-be-32-chars-long!!";
    private static final String ROUTE_ID   = "order-route";

    private RateLimitProperties properties;
    private ClientKeyExtractor  extractor;
    private SecretKey           signingKey;

    @BeforeEach
    void setUp() {
        properties = new RateLimitProperties();
        extractor  = new ClientKeyExtractor(properties, JWT_SECRET);
        signingKey = Keys.hmacShaKeyFor(JWT_SECRET.getBytes(StandardCharsets.UTF_8));
    }

    // -------------------------------------------------------------------------
    // USER_ID strategy
    // -------------------------------------------------------------------------

    @Nested
    @DisplayName("USER_ID strategy")
    class UserIdStrategy {

        @BeforeEach
        void setStrategy() {
            properties.setKeyStrategy(RateLimitProperties.KeyStrategy.USER_ID);
        }

        @Test
        @DisplayName("extracts subject from valid JWT")
        void extractsJwtSubject() {
            String token = Jwts.builder()
                    .subject("alice")
                    .expiration(new Date(System.currentTimeMillis() + 60_000))
                    .signWith(signingKey)
                    .compact();

            var exchange = MockServerWebExchange.from(
                    MockServerHttpRequest.get("/api/orders")
                            .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                            .build());

            String key = extractor.extract(exchange, ROUTE_ID);
            assertThat(key).isEqualTo("rl:order-route:user:alice");
        }

        @Test
        @DisplayName("falls back to IP when Authorization header is missing")
        void fallsBackToIp_noHeader() {
            var exchange = MockServerWebExchange.from(
                    MockServerHttpRequest.get("/api/orders").build());

            String key = extractor.extract(exchange, ROUTE_ID);
            assertThat(key).startsWith("rl:order-route:ip:");
        }

        @Test
        @DisplayName("falls back to IP when JWT is malformed")
        void fallsBackToIp_malformedJwt() {
            var exchange = MockServerWebExchange.from(
                    MockServerHttpRequest.get("/api/orders")
                            .header(HttpHeaders.AUTHORIZATION, "Bearer not.a.real.token")
                            .build());

            String key = extractor.extract(exchange, ROUTE_ID);
            assertThat(key).startsWith("rl:order-route:ip:");
        }

        @Test
        @DisplayName("respects X-Forwarded-For header when falling back to IP")
        void fallsBackToForwardedIp() {
            var exchange = MockServerWebExchange.from(
                    MockServerHttpRequest.get("/api/orders")
                            .header("X-Forwarded-For", "203.0.113.42, 10.0.0.1")
                            .build());

            String key = extractor.extract(exchange, ROUTE_ID);
            assertThat(key).isEqualTo("rl:order-route:ip:203.0.113.42");
        }
    }

    // -------------------------------------------------------------------------
    // IP strategy
    // -------------------------------------------------------------------------

    @Nested
    @DisplayName("IP strategy")
    class IpStrategy {

        @BeforeEach
        void setStrategy() {
            properties.setKeyStrategy(RateLimitProperties.KeyStrategy.IP);
        }

        @Test
        @DisplayName("uses X-Forwarded-For first address when present")
        void usesForwardedFor() {
            var exchange = MockServerWebExchange.from(
                    MockServerHttpRequest.get("/api/data")
                            .header("X-Forwarded-For", "198.51.100.10, 172.16.0.1")
                            .build());

            String key = extractor.extract(exchange, "data-route");
            assertThat(key).isEqualTo("rl:data-route:ip:198.51.100.10");
        }
    }

    // -------------------------------------------------------------------------
    // API_KEY strategy
    // -------------------------------------------------------------------------

    @Nested
    @DisplayName("API_KEY strategy")
    class ApiKeyStrategy {

        @BeforeEach
        void setStrategy() {
            properties.setKeyStrategy(RateLimitProperties.KeyStrategy.API_KEY);
        }

        @Test
        @DisplayName("extracts X-Api-Key header value")
        void extractsApiKey() {
            var exchange = MockServerWebExchange.from(
                    MockServerHttpRequest.get("/api/users")
                            .header("X-Api-Key", "sk-test-abc123")
                            .build());

            String key = extractor.extract(exchange, "user-route");
            assertThat(key).isEqualTo("rl:user-route:apikey:sk-test-abc123");
        }

        @Test
        @DisplayName("falls back to IP when X-Api-Key is absent")
        void fallsBackToIp_noApiKey() {
            var exchange = MockServerWebExchange.from(
                    MockServerHttpRequest.get("/api/users").build());

            String key = extractor.extract(exchange, "user-route");
            assertThat(key).startsWith("rl:user-route:ip:");
        }
    }

    // -------------------------------------------------------------------------
    // Key format
    // -------------------------------------------------------------------------

    @Test
    @DisplayName("key always starts with 'rl:' prefix")
    void keyAlwaysHasPrefix() {
        var exchange = MockServerWebExchange.from(
                MockServerHttpRequest.get("/api/public").build());

        String key = extractor.extract(exchange, "public-route");
        assertThat(key).startsWith("rl:");
    }
}

