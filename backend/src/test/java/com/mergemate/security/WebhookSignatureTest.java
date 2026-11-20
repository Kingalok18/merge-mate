package com.mergemate.security;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;

class WebhookSignatureTest {

    // Example from GitHub's docs ("Validating webhook deliveries")
    private static final String SECRET = "It's a Secret to Everybody";
    private static final byte[] BODY = "Hello, World!".getBytes(StandardCharsets.UTF_8);
    private static final String EXPECTED =
            "sha256=757107ea0eb2509fc211221cce984b8a37570b6d7586c22c46f4379c8b043e17";

    @Test
    void matchesGitHubDocumentationExample() {
        assertThat(WebhookSignature.sign(SECRET, BODY)).isEqualTo(EXPECTED);
        assertThat(WebhookSignature.isValid(SECRET, BODY, EXPECTED)).isTrue();
    }

    @Test
    void wrongSecretIsRejected() {
        assertThat(WebhookSignature.isValid("another secret", BODY, EXPECTED)).isFalse();
    }

    @Test
    void changedBodyIsRejected() {
        byte[] changed = "Hello, World?".getBytes(StandardCharsets.UTF_8);
        assertThat(WebhookSignature.isValid(SECRET, changed, EXPECTED)).isFalse();
    }

    @Test
    void missingSignatureIsRejected() {
        assertThat(WebhookSignature.isValid(SECRET, BODY, null)).isFalse();
        assertThat(WebhookSignature.isValid(SECRET, BODY, "")).isFalse();
    }
}
