package com.mergemate.security;

import com.mergemate.config.AppProperties;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class JwtUtilTest {

    static AppProperties props(String secret, int hours) {
        return new AppProperties(new AppProperties.Jwt(secret, hours), "token-key",
                "http://localhost:8080", "http://localhost:5173", new AppProperties.GitHub(true));
    }

    private final JwtUtil jwtUtil = new JwtUtil(props("a-test-secret-that-is-at-least-32-characters-long", 1));

    @Test
    void validTokenGivesBackUserId() {
        String token = jwtUtil.generateToken(42L, "octocat");
        assertThat(jwtUtil.validateAndGetUserId(token)).contains(42L);
    }

    @Test
    void tamperedTokenIsRejected() {
        String token = jwtUtil.generateToken(42L, "octocat");
        String tampered = token.substring(0, token.length() - 2) + "xx";
        assertThat(jwtUtil.validateAndGetUserId(tampered)).isEmpty();
    }

    @Test
    void tokenSignedWithAnotherSecretIsRejected() {
        var other = new JwtUtil(props("some-other-secret-that-is-also-32-characters-plus", 1));
        assertThat(jwtUtil.validateAndGetUserId(other.generateToken(42L, "x"))).isEmpty();
    }

    @Test
    void expiredTokenIsRejected() {
        var expired = new JwtUtil(props("a-test-secret-that-is-at-least-32-characters-long", 0));
        assertThat(expired.validateAndGetUserId(expired.generateToken(42L, "x"))).isEmpty();
    }

    @Test
    void garbageIsRejected() {
        assertThat(jwtUtil.validateAndGetUserId("not-a-jwt")).isEmpty();
    }

    @Test
    void shortSecretIsNotAllowed() {
        assertThatThrownBy(() -> new JwtUtil(props("short", 1)))
                .isInstanceOf(IllegalStateException.class);
    }
}
