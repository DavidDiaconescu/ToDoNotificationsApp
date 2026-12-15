package com.todo.gateway.auth;

public class UsernameTakenException extends RuntimeException {
    public UsernameTakenException(String username) {
        super("Username '" + username + "' is already taken");
    }
}
