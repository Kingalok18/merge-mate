package com.mergemate.security;

import com.mergemate.config.AppProperties;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class TokenCipherTest {

    private static TokenCipher cipher(String key) {
        return new TokenCipher(new AppProperties(new AppProperties.Jwt("x".repeat(32), 1), key,
                "", "", new AppProperties.GitHub(true)));
    }

    @Test
    void encryptThenDecryptGivesOriginal() {
        TokenCipher c = cipher("my-key");
        String enc = c.encrypt("gho_exampleToken123");
        assertThat(enc).doesNotContain("gho_exampleToken123");
        assertThat(c.decrypt(enc)).isEqualTo("gho_exampleToken123");
    }

    @Test
    void sameTokenEncryptsDifferentlyEachTime() {
        TokenCipher c = cipher("my-key");
        assertThat(c.encrypt("abc")).isNotEqualTo(c.encrypt("abc"));
    }

    @Test
    void wrongKeyCannotDecrypt() {
        String enc = cipher("key-one").encrypt("secret");
        assertThatThrownBy(() -> cipher("key-two").decrypt(enc))
                .isInstanceOf(IllegalStateException.class);
    }
}
