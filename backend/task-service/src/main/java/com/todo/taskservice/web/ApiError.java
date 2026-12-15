package com.todo.taskservice.web;

import java.time.Instant;
import java.util.Map;

/** Same error shape as the gateway, so the gateway can pass errors through unchanged. */
public record ApiError(int status, String error, String message, Map<String, String> fieldErrors, Instant timestamp) {

    public static ApiError of(int status, String error, String message) {
        return new ApiError(status, error, message, Map.of(), Instant.now());
    }
}
