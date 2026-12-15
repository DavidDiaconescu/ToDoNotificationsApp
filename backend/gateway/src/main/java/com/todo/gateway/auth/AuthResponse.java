package com.todo.gateway.auth;

public record AuthResponse(String token, Long userId, String username) {
}
