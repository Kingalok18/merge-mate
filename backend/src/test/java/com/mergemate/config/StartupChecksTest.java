package com.mergemate.config;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class StartupChecksTest {

    private static AppProperties props(boolean fake, String jwtSecret, String tokenKey) {
        return new AppProperties(new AppProperties.Jwt(jwtSecret, 24), tokenKey,
                "http://localhost:8080", "http://localhost:5173", new AppProperties.GitHub(fake));
    }

    private static final String DEFAULT_JWT = "change-me-to-a-long-random-string-at-least-32-chars";
    private static final String DEFAULT_KEY = "change-me-another-long-random-string";

    @Test
    void demoModeAllowsDefaults() {
        assertThatCode(() -> new StartupChecks(props(true, DEFAULT_JWT, DEFAULT_KEY), "not-set").run(null))
                .doesNotThrowAnyException();
    }

    @Test
    void realModeRefusesDefaultSecrets() {
        assertThatThrownBy(() -> new StartupChecks(props(false, DEFAULT_JWT, DEFAULT_KEY), "not-set").run(null))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("JWT_SECRET")
                .hasMessageContaining("TOKEN_KEY")
                .hasMessageContaining("GITHUB_CLIENT_ID");
    }

    @Test
    void realModeWithOwnSecretsStarts() {
        var p = props(false, "my-own-long-random-jwt-secret-1234567890", "my-own-token-key");
        assertThatCode(() -> new StartupChecks(p, "Ov23liAbc").run(null)).doesNotThrowAnyException();
    }
}
