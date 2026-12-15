package com.todo.taskservice.messaging;

import com.todo.taskservice.domain.Priority;

import java.time.Instant;

/** Kafka event: a fact about a task, appended to the task-events log. */
public record TaskEvent(TaskEventType eventType, Long taskId, Long userId, Priority priority, Instant timestamp) {
}
