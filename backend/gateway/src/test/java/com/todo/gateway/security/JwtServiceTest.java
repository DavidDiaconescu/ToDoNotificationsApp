package com.todo.gateway.security;

import io.jsonwebtoken.ExpiredJwtException;
import io.jsonwebtoken.JwtException;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Base64;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Unit tests: no Spring context, time controlled by a mutable Clock. */
class JwtServiceTest {

    private static final String SECRET = Base64.getEncoder()
            .encodeToString("unit-test-secret-that-is-at-least-32-bytes!".getBytes(StandardCharsets.UTF_8));
    private static final JwtProperties PROPERTIES = new JwtProperties(SECRET, Duration.ofMinutes(60));

    /** A clock whose time the test can move forward. */
    static final class MutableClock extends Clock {
        private Instant now;

        MutableClock(Instant start) {
            this.now = start;
        }

        void advance(Duration duration) {
            now = now.plus(duration);
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }

    @Test
    void issuedTokenVerifiesToTheSameUser() {
        JwtService service = new JwtService(PROPERTIES, Clock.systemUTC());
        JwtService.IssuedToken issued = service.issue(42L, "alice");

        assertThat(issued.expiresInSeconds()).isEqualTo(3600);
        assertThat(service.verify(issued.token())).isEqualTo(new AuthenticatedUser(42L, "alice"));
    }

    @Test
    void tokenExpiresAfterConfiguredLifetime() {
        MutableClock clock = new MutableClock(Instant.parse("2026-01-01T10:00:00Z"));
        JwtService service = new JwtService(PROPERTIES, clock);
        String token = service.issue(1L, "bob").token();

        clock.advance(Duration.ofMinutes(59));
        assertThat(service.verify(token).id()).isEqualTo(1L);

        clock.advance(Duration.ofMinutes(2));
        assertThatThrownBy(() -> service.verify(token)).isInstanceOf(ExpiredJwtException.class);
    }

    @Test
    void unsignedTokenIsRejected() {
        JwtService service = new JwtService(PROPERTIES, Clock.systemUTC());
        Base64.Encoder b64 = Base64.getUrlEncoder().withoutPadding();
        String header = b64.encodeToString("{\"alg\":\"none\"}".getBytes(StandardCharsets.UTF_8));
        String payload = b64.encodeToString("{\"sub\":\"1\",\"exp\":4102444800}".getBytes(StandardCharsets.UTF_8));

        assertThatThrownBy(() -> service.verify(header + "." + payload + "."))
                .isInstanceOf(JwtException.class);
    }

    @Test
    void shortSecretFailsFast() {
        String shortSecret = Base64.getEncoder().encodeToString("too-short".getBytes(StandardCharsets.UTF_8));
        assertThatThrownBy(() -> new JwtProperties(shortSecret, Duration.ofMinutes(60)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("at least 32 bytes");
    }

    @Test
    void missingSecretFailsFast() {
        assertThatThrownBy(() -> new JwtProperties(" ", Duration.ofMinutes(60)))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
