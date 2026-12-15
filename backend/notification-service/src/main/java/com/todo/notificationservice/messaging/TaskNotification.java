package com.todo.notificationservice.messaging;

import java.time.Instant;

/** Message received from RabbitMQ and forwarded unchanged to the browser. */
public record TaskNotification(String type, Long taskId, Long userId, String title, String message,
                               Instant timestamp) {
}
