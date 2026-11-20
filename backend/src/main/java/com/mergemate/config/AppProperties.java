package com.mergemate.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * All "app.*" settings from application.yml in one typed object.
 */
@ConfigurationProperties(prefix = "app")
public record AppProperties(
        Jwt jwt,
        String tokenKey,
        String publicUrl,
        String frontendUrl,
        GitHub github) {

    public record Jwt(String secret, int expiryHours) {}

    public record GitHub(boolean fake) {}
}
