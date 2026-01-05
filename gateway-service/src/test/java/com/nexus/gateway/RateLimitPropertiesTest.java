package com.nexus.gateway;

import com.nexus.gateway.config.RateLimitProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("RateLimitProperties")
class RateLimitPropertiesTest {

    private RateLimitProperties properties;

    @BeforeEach
    void setUp() {
        properties = new RateLimitProperties();
        properties.setDefaultLimit(100);
        properties.setDefaultWindowSeconds(60);

        RateLimitProperties.RouteLimit authOverride = new RateLimitProperties.RouteLimit();
        authOverride.setLimit(10);
        authOverride.setWindowSeconds(60);
        properties.getRoutes().put("auth-route", authOverride);
    }

    @Test
    @DisplayName("limitFor returns route override when route exists")
    void limitFor_returnsOverride() {
        assertThat(properties.limitFor("auth-route")).isEqualTo(10);
    }

    @Test
    @DisplayName("limitFor returns default when route has no override")
    void limitFor_returnsDefault() {
        assertThat(properties.limitFor("unknown-route")).isEqualTo(100);
    }

    @Test
    @DisplayName("windowFor returns route override when route exists")
    void windowFor_returnsOverride() {
        assertThat(properties.windowFor("auth-route")).isEqualTo(60);
    }

    @Test
    @DisplayName("windowFor returns default when route has no override")
    void windowFor_returnsDefault() {
        assertThat(properties.windowFor("unknown-route")).isEqualTo(60);
    }

    @Test
    @DisplayName("default key strategy is USER_ID")
    void defaultKeyStrategy() {
        assertThat(new RateLimitProperties().getKeyStrategy())
                .isEqualTo(RateLimitProperties.KeyStrategy.USER_ID);
    }
}
