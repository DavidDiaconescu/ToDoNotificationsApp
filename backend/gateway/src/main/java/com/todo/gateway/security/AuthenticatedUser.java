package com.todo.gateway.security;

/**
 * The authenticated principal, built only from a verified token's claims.
 * Controllers receive it with {@code @AuthenticationPrincipal AuthenticatedUser user};
 * its id is what the gateway forwards to internal services as X-User-Id.
 */
public record AuthenticatedUser(Long id, String username) {
}
