package com.todo.gateway.security;

/** The principal put into the SecurityContext once a JWT has been validated. */
public record AuthenticatedUser(Long userId, String username) {
}
