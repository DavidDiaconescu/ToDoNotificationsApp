package com.todo.taskservice.messaging;

import com.todo.taskservice.domain.Task;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;

import java.time.Instant;

/**
 * Publishes what happened to a task, to two different kinds of middleware:
 *
 * - RabbitMQ (message broker): a notification *message*, routed by key (task.created, ...) to a queue and
 *   consumed once by notification-service, which pushes it to the user's browser. Once consumed it is gone.
 *
 * - Kafka (event streaming): a *fact* appended to the durable, ordered task-events log. Consumers read it at
 *   their own pace and can replay it from the beginning, e.g. stats-service rebuilds its counters on restart.
 *   The key is the userId, so all events of a user land in the same partition and stay in order.
 *
 * Publishing is best effort: if a broker is down the task operation still succeeds and a warning is logged.
 */
@Slf4j
@Component
public class TaskEventPublisher {

    private final RabbitTemplate rabbitTemplate;
    private final KafkaTemplate<String, Object> kafkaTemplate;
    private final String exchange;
    private final String topic;

    public TaskEventPublisher(RabbitTemplate rabbitTemplate, KafkaTemplate<String, Object> kafkaTemplate,
                              @Value("${app.rabbitmq.exchange}") String exchange,
                              @Value("${app.kafka.topic}") String topic) {
        this.rabbitTemplate = rabbitTemplate;
        this.kafkaTemplate = kafkaTemplate;
        this.exchange = exchange;
        this.topic = topic;
    }

    public void publish(TaskEventType type, Task task) {
        Instant now = Instant.now();
        sendNotification(new TaskNotification(type, task.getId(), task.getUserId(), task.getTitle(),
                messageFor(type, task), now));
        sendEvent(new TaskEvent(type, task.getId(), task.getUserId(), task.getPriority(), now));
    }

    private void sendNotification(TaskNotification notification) {
        try {
            rabbitTemplate.convertAndSend(exchange, notification.type().routingKey(), notification);
        } catch (Exception e) {
            log.warn("Could not publish {} to RabbitMQ: {}", notification.type(), e.getMessage());
        }
    }

    private void sendEvent(TaskEvent event) {
        try {
            kafkaTemplate.send(topic, String.valueOf(event.userId()), event)
                    .whenComplete((result, error) -> {
                        if (error != null) {
                            log.warn("Could not publish {} to Kafka: {}", event.eventType(), error.getMessage());
                        }
                    });
        } catch (Exception e) {
            log.warn("Could not publish {} to Kafka: {}", event.eventType(), e.getMessage());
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
