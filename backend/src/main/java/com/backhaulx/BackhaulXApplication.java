package com.backhaulx;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * Entry point for the BackhaulX Modular Monolith backend.
 *
 * <p>{@code @SpringBootApplication} enables:
 * <ul>
 *   <li>Auto-configuration (Spring Web, JPA, Flyway, Actuator, etc.)</li>
 *   <li>Component scanning under {@code com.backhaulx} and all sub-packages</li>
 *   <li>Java-based Spring configuration</li>
 * </ul>
 */
@SpringBootApplication
public class BackhaulXApplication {

    public static void main(String[] args) {
        SpringApplication.run(BackhaulXApplication.class, args);
    }
}

