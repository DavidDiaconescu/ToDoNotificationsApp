package com.todo.notificationservice.security;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;

/**
 * Verifies JWTs issued by the gateway. Only verification lives here: this service never issues tokens.
 * Same HS256 secret as the gateway (env JWT_SECRET, base64). A secret shorter than 32 bytes makes
 * Keys.hmacShaKeyFor throw, so the service fails at startup instead of on the first CONNECT.
 */
@Service
public class JwtService {

    private final SecretKey key;

    public JwtService(@Value("${app.jwt.secret}") String base64Secret) {
        this.key = Keys.hmacShaKeyFor(Decoders.BASE64.decode(base64Secret.trim()));
    }

    /** @throws io.jsonwebtoken.JwtException if the token is invalid, tampered with or expired */
    public StompPrincipal parse(String token) {
        Claims claims = Jwts.parser().verifyWith(key).build().parseSignedClaims(token).getPayload();
        return new StompPrincipal(claims.getSubject(), claims.get("username", String.class));
    }
}
