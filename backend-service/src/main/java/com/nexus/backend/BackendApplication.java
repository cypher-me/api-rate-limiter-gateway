package com.nexus.backend;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * Sample downstream backend service.
 *
 * <p>Simulates three resource domains routed by the gateway:
 * users, orders, and data.  All responses are synthetic — no
 * persistence layer is included so the service starts with zero
 * external dependencies.</p>
 */
@SpringBootApplication
public class BackendApplication {

    public static void main(String[] args) {
        SpringApplication.run(BackendApplication.class, args);
    }
}
