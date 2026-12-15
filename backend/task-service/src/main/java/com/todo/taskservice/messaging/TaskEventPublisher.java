package com.todo.taskservice.messaging;

import com.todo.taskservice.domain.Task;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Instant;

/**
 * Publishes what happened to a task.
 * RabbitMQ (message broker): a notification message, routed by key (task.created, ...) and consumed once
 * by notification-service, which pushes it to the user's browser.
 * Publishing is best effort: if the broker is down the task operation still succeeds and a warning is logged.
 */
@Slf4j
@Component
public class TaskEventPublisher {

    private final RabbitTemplate rabbitTemplate;
    private final String exchange;

    public TaskEventPublisher(RabbitTemplate rabbitTemplate, @Value("${app.rabbitmq.exchange}") String exchange) {
        this.rabbitTemplate = rabbitTemplate;
        this.exchange = exchange;
    }

    public void publish(TaskEventType type, Task task) {
        Instant now = Instant.now();
        sendNotification(new TaskNotification(type, task.getId(), task.getUserId(), task.getTitle(),
                messageFor(type, task), now));
    }

    private void sendNotification(TaskNotification notification) {
        try {
            rabbitTemplate.convertAndSend(exchange, notification.type().routingKey(), notification);
        } catch (Exception e) {
            log.warn("Could not publish {} to RabbitMQ: {}", notification.type(), e.getMessage());
        }
    }

    private static String messageFor(TaskEventType type, Task task) {
        return switch (type) {
            case TASK_CREATED -> "Task \"" + task.getTitle() + "\" created (priority " + task.getPriority() + ")";
            case TASK_UPDATED -> "Task \"" + task.getTitle() + "\" updated";
            case TASK_COMPLETED -> "Task \"" + task.getTitle() + "\" completed";
            case TASK_DELETED -> "Task \"" + task.getTitle() + "\" deleted";
        };
    }
}
