package com.todo.taskservice.messaging;

import java.time.Instant;

/** RabbitMQ message: a human-readable notification for one user. */
public record TaskNotification(TaskEventType type, Long taskId, Long userId, String title, String message,
                               Instant timestamp) {
}
