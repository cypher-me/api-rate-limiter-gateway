package com.nexus.gateway.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.ClassPathResource;
import org.springframework.data.redis.connection.ReactiveRedisConnectionFactory;
import org.springframework.data.redis.connection.RedisStandaloneConfiguration;
import org.springframework.data.redis.connection.lettuce.LettuceClientConfiguration;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.ReactiveRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.data.redis.serializer.RedisSerializationContext;
import org.springframework.data.redis.serializer.StringRedisSerializer;
import org.springframework.scripting.support.ResourceScriptSource;

import java.time.Duration;
import java.util.List;

/**
 * Redis infrastructure beans.
 *
 * <p>Uses Lettuce as the reactive Redis driver. The connection factory is
 * configured for a standalone Redis instance; sentinel or cluster configuration
 * can be substituted by replacing {@link LettuceConnectionFactory}.</p>
 *
 * <p>The Lua script bean is eagerly loaded from the classpath and registered
 * with Redis on first execution via {@code SCRIPT LOAD}, making subsequent
 * invocations a cheap {@code EVALSHA}.</p>
 */
@Configuration
public class RedisConfig {

    @Value("${spring.data.redis.host:localhost}")
    private String redisHost;

    @Value("${spring.data.redis.port:6379}")
    private int redisPort;

    @Value("${spring.data.redis.password:}")
    private String redisPassword;

    @Value("${spring.data.redis.timeout:2000}")
    private long commandTimeout;

    // -------------------------------------------------------------------------
    // Connection factory
    // -------------------------------------------------------------------------

    @Bean
    public ReactiveRedisConnectionFactory reactiveRedisConnectionFactory() {
        RedisStandaloneConfiguration server = new RedisStandaloneConfiguration(redisHost, redisPort);

        if (redisPassword != null && !redisPassword.isBlank()) {
            server.setPassword(redisPassword);
        }

        LettuceClientConfiguration client = LettuceClientConfiguration.builder()
                .commandTimeout(Duration.ofMillis(commandTimeout))
                .build();

        return new LettuceConnectionFactory(server, client);
    }

    // -------------------------------------------------------------------------
    // Reactive template (String / String)
    // -------------------------------------------------------------------------

    @Bean
    public ReactiveRedisTemplate<String, String> reactiveRedisTemplate(
            ReactiveRedisConnectionFactory factory) {

        StringRedisSerializer serializer = new StringRedisSerializer();

        RedisSerializationContext<String, String> ctx =
                RedisSerializationContext.<String, String>newSerializationContext(serializer)
                        .value(serializer)
                        .hashKey(serializer)
                        .hashValue(serializer)
                        .build();

        return new ReactiveRedisTemplate<>(factory, ctx);
    }

    // -------------------------------------------------------------------------
    // Sliding-window Lua script
    // -------------------------------------------------------------------------

    /**
     * Loads the sliding-window rate-limit Lua script from the classpath.
     *
     * <p>The script accepts two keys: {@code [counterKey, windowKey]} and two
     * arguments: {@code [limit, windowSeconds]}.  It returns a three-element
     * array {@code [allowed, remaining, ttl]}.</p>
     */
    @Bean
    public DefaultRedisScript<List> slidingWindowScript() {
        DefaultRedisScript<List> script = new DefaultRedisScript<>();
        script.setScriptSource(
                new ResourceScriptSource(new ClassPathResource("scripts/rate_limit.lua")));
        script.setResultType(List.class);
        return script;
    }
}
