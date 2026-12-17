package com.todo.gateway.security;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.JwtParser;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import java.time.Clock;
import java.time.Instant;
import java.util.Date;

/**
 * Issues and verifies HS256-signed JWTs. Never logs token values.
 * Stateless: any gateway instance (and notification-service) holding the same secret can verify
 * a token issued by another instance, so nginx needs no sticky sessions.
 */
@Slf4j
@Service
public class JwtService {

    static final String USERNAME_CLAIM = "username";

    private final JwtProperties properties;
    private final Clock clock;
    private final SecretKey key;
    private final JwtParser parser;

    public JwtService(JwtProperties properties, Clock clock) {
        this.properties = properties;
        this.clock = clock;
        this.key = Keys.hmacShaKeyFor(properties.secretBytes());
        this.parser = Jwts.parser()
                .verifyWith(key)                                 // signature required and checked; alg "none" rejected
                .clock(() -> Date.from(clock.instant()))         // injectable time, so expiry is testable
                .build();
        if (JwtProperties.DEV_ONLY_SECRET.equals(properties.secret())) {
            log.warn("Using the development JWT secret. Set JWT_SECRET before deploying.");
        }
    }

    /** A signed token plus its lifetime in seconds. */
    public record IssuedToken(String token, long expiresInSeconds) {
    }

    public IssuedToken issue(Long userId, String username) {
        Instant now = clock.instant();
        Instant expiresAt = now.plus(properties.expiration());
        String token = Jwts.builder()
                .subject(String.valueOf(userId))
                .claim(USERNAME_CLAIM, username)
                .issuedAt(Date.from(now))
                .expiration(Date.from(expiresAt))
                .signWith(key, Jwts.SIG.HS256)
                .compact();
        return new IssuedToken(token, properties.expiration().toSeconds());
    }

    /**
     * Verifies signature and expiry and returns the principal.
     *
     * @throws JwtException if the token is malformed, tampered with, expired or not signed with our key
     */
    public AuthenticatedUser verify(String token) {
        Claims claims = parser.parseSignedClaims(token).getPayload();
        Long userId;
        try {
            userId = Long.valueOf(claims.getSubject());
        } catch (NumberFormatException e) {
            throw new JwtException("Token subject is not a user id");
        }
        return new AuthenticatedUser(userId, claims.get(USERNAME_CLAIM, String.class));
    }
}
