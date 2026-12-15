package com.todo.notificationservice.security;

import java.security.Principal;

/** The user of a WebSocket session, taken from the JWT. getName() is the user id. */
public record StompPrincipal(String userId, String username) implements Principal {

    @Override
    public String getName() {
        return userId;
    }
}
