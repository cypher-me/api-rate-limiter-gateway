package com.nexus.gateway;

import com.nexus.gateway.model.RateLimitResult;
import com.nexus.gateway.service.RateLimiterService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.ReactiveRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("RateLimiterService")
class RateLimiterServiceTest {

    @Mock
    private ReactiveRedisTemplate<String, String> redisTemplate;

    @Mock
    private DefaultRedisScript<List> slidingWindowScript;

    private RateLimiterService service;

    @BeforeEach
    void setUp() {
        service = new RateLimiterService(redisTemplate, slidingWindowScript);
    }

    // -------------------------------------------------------------------------
    // Allowed
    // -------------------------------------------------------------------------

    @Test
    @DisplayName("returns allowed=true when Lua script returns [1, remaining, ttl]")
    void evaluate_allowed() {
        List<Long> scriptResult = List.of(1L, 67L, 45L);
        when(redisTemplate.execute(any(), anyList(), anyList()))
                .thenReturn(Flux.just(scriptResult));

        StepVerifier.create(service.evaluate("rl:order-route:user:alice", 100, 60))
                .assertNext(result -> {
                    assertThat(result.allowed()).isTrue();
                    assertThat(result.remaining()).isEqualTo(67L);
                    assertThat(result.limit()).isEqualTo(100L);
                    assertThat(result.resetAfterSeconds()).isEqualTo(45L);
                })
                .verifyComplete();
    }

    // -------------------------------------------------------------------------
    // Denied
    // -------------------------------------------------------------------------

    @Test
    @DisplayName("returns allowed=false when Lua script returns [0, 0, ttl]")
    void evaluate_denied() {
        List<Long> scriptResult = List.of(0L, 0L, 23L);
        when(redisTemplate.execute(any(), anyList(), anyList()))
                .thenReturn(Flux.just(scriptResult));

        StepVerifier.create(service.evaluate("rl:order-route:user:alice", 100, 60))
                .assertNext(result -> {
                    assertThat(result.allowed()).isFalse();
                    assertThat(result.remaining()).isEqualTo(0L);
                    assertThat(result.resetAfterSeconds()).isEqualTo(23L);
                })
                .verifyComplete();
    }

    // -------------------------------------------------------------------------
    // Fail-open
    // -------------------------------------------------------------------------

    @Test
    @DisplayName("fails open when Redis throws an exception")
    void evaluate_failOpen_onRedisError() {
        when(redisTemplate.execute(any(), anyList(), anyList()))
                .thenReturn(Flux.error(new RuntimeException("Redis connection refused")));

        StepVerifier.create(service.evaluate("rl:order-route:user:alice", 100, 60))
                .assertNext(result -> {
                    assertThat(result.allowed()).isTrue();
                    assertThat(result.remaining()).isEqualTo(100L);
                })
                .verifyComplete();
    }

    // -------------------------------------------------------------------------
    // Edge cases
    // -------------------------------------------------------------------------

    @Test
    @DisplayName("handles Integer values from Lua script (not just Long)")
    void evaluate_handlesIntegerReturnType() {
        List<Integer> scriptResult = List.of(1, 99, 60);
        when(redisTemplate.execute(any(), anyList(), anyList()))
                .thenReturn(Flux.just(scriptResult));

        StepVerifier.create(service.evaluate("rl:test:ip:127.0.0.1", 100, 60))
                .assertNext(result -> {
                    assertThat(result.allowed()).isTrue();
                    assertThat(result.remaining()).isEqualTo(99L);
                })
                .verifyComplete();
    }

    @Test
    @DisplayName("fails open when Lua script returns empty flux")
    void evaluate_failOpen_onEmptyResult() {
        when(redisTemplate.execute(any(), anyList(), anyList()))
                .thenReturn(Flux.empty());

        StepVerifier.create(service.evaluate("rl:test:user:bob", 50, 60))
                .assertNext(result -> assertThat(result.allowed()).isTrue())
                .verifyComplete();
    }

    // -------------------------------------------------------------------------
    // RateLimitResult record tests
    // -------------------------------------------------------------------------

    @Test
    @DisplayName("RateLimitResult.allowed factory creates correct record")
    void rateLimitResult_allowed_factory() {
        RateLimitResult result = RateLimitResult.allowed(49L, 50L, 30L);
        assertThat(result.allowed()).isTrue();
        assertThat(result.remaining()).isEqualTo(49L);
        assertThat(result.limit()).isEqualTo(50L);
        assertThat(result.resetAfterSeconds()).isEqualTo(30L);
    }

    @Test
    @DisplayName("RateLimitResult.denied factory creates correct record")
    void rateLimitResult_denied_factory() {
        RateLimitResult result = RateLimitResult.denied(50L, 12L);
        assertThat(result.allowed()).isFalse();
        assertThat(result.remaining()).isEqualTo(0L);
        assertThat(result.limit()).isEqualTo(50L);
    }

    @Test
    @DisplayName("RateLimitResult.failOpen returns allowed with full limit")
    void rateLimitResult_failOpen() {
        RateLimitResult result = RateLimitResult.failOpen(100L);
        assertThat(result.allowed()).isTrue();
        assertThat(result.remaining()).isEqualTo(100L);
        assertThat(result.resetAfterSeconds()).isEqualTo(0L);
    }
}


