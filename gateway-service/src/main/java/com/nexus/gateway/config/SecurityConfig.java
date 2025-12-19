package com.nexus.gateway.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.reactive.EnableWebFluxSecurity;
import org.springframework.security.config.web.server.ServerHttpSecurity;
import org.springframework.security.web.server.SecurityWebFilterChain;

/**
 * Minimal WebFlux security configuration.
 *
 * <p>The gateway itself does <em>not</em> enforce authentication — that
 * responsibility belongs to downstream services.  Security here is scoped to:</p>
 * <ul>
 *   <li>Disabling the default login form (this is an API-only gateway).</li>
 *   <li>Permitting all inbound traffic so the rate-limit filter remains the
 *       single ingress control point.</li>
 *   <li>Disabling CSRF (not applicable to stateless REST APIs).</li>
 * </ul>
 *
 * <p>JWT token <em>parsing</em> for key extraction is handled separately in
 * {@link com.nexus.gateway.service.ClientKeyExtractor} without involving
 * Spring Security's authentication pipeline.</p>
 */
@Configuration
@EnableWebFluxSecurity
public class SecurityConfig {

    @Bean
    public SecurityWebFilterChain springSecurityFilterChain(ServerHttpSecurity http) {
        return http
                .csrf(ServerHttpSecurity.CsrfSpec::disable)
                .httpBasic(ServerHttpSecurity.HttpBasicSpec::disable)
                .formLogin(ServerHttpSecurity.FormLoginSpec::disable)
                .authorizeExchange(exchanges -> exchanges
                        .anyExchange().permitAll())
                .build();
    }
}
