package com.todo.gateway.security;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;
import java.util.Base64;

/**
 * JWT settings bound from {@code app.jwt.*}. Validated in the constructor, so a missing,
 * non-base64 or too-short secret stops the gateway at startup (fail fast).
 *
 * @param secret     base64-encoded HMAC key; at least 32 bytes (256 bits) after decoding, as HS256 requires.
 *                   Every gateway instance (and notification-service) must use the same value.
 * @param expiration token lifetime, e.g. {@code 60m}
 */
@ConfigurationProperties(prefix = "app.jwt")
public record JwtProperties(String secret, Duration expiration) {

    /** The development default from application.properties; used only to log a warning. */
    public static final String DEV_ONLY_SECRET = "ZGV2LW9ubHktand0LXNlY3JldC1ETy1OT1QtVVNFLUlOLVBST0RVQ1RJT04hIQ==";

    static final int MIN_SECRET_BYTES = 32;

    public JwtProperties {
        if (secret == null || secret.isBlank()) {
            throw new IllegalArgumentException("app.jwt.secret (env JWT_SECRET) must be set");
        }
        byte[] key;
        try {
            key = Base64.getDecoder().decode(secret.trim());
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("app.jwt.secret must be base64-encoded", e);
        }
        if (key.length < MIN_SECRET_BYTES) {
            throw new IllegalArgumentException("app.jwt.secret must decode to at least " + MIN_SECRET_BYTES
                    + " bytes (256 bits) for HS256, got " + key.length);
        }
        if (expiration == null || expiration.isZero() || expiration.isNegative()) {
            throw new IllegalArgumentException("app.jwt.expiration must be a positive duration");
        }
        secret = secret.trim();
    }

    public byte[] secretBytes() {
        return Base64.getDecoder().decode(secret);
    }
}
