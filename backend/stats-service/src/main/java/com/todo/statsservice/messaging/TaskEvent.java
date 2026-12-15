package com.todo.statsservice.messaging;

import java.time.Instant;

/** Event read from the task-events topic (published by task-service). */
public record TaskEvent(String eventType, Long taskId, Long userId, String priority, Instant timestamp) {
}
