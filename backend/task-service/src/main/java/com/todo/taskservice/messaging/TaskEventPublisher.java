package com.todo.taskservice.messaging;

/**
 * Placeholder: publishes task events.
 * TODO: RabbitMQ -> exchange ${app.rabbitmq.exchange} (consumed by notification-service);
 *       Kafka    -> topic ${app.kafka.topic} with TaskCreated / TaskCompleted (consumed by stats-service).
 */
public class TaskEventPublisher {
}
