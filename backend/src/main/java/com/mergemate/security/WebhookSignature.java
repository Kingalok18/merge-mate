package com.mergemate.security;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;

/**
 * GitHub signs every webhook body with the repo's secret:
 *   X-Hub-Signature-256: sha256=<hex HMAC-SHA256(secret, body)>
 * We compute the same value and compare in constant time.
 */
public final class WebhookSignature {

    private WebhookSignature() {}

    public static String sign(String secret, byte[] body) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return "sha256=" + HexFormat.of().formatHex(mac.doFinal(body));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    public static boolean isValid(String secret, byte[] body, String signatureHeader) {
        if (signatureHeader == null || secret == null) {
            return false;
        }
        byte[] expected = sign(secret, body).getBytes(StandardCharsets.UTF_8);
        byte[] actual = signatureHeader.trim().getBytes(StandardCharsets.UTF_8);
        // MessageDigest.isEqual takes the same time whether the first or last byte differs,
        // so an attacker can't guess the signature byte by byte.
        return MessageDigest.isEqual(expected, actual);
    }
}
