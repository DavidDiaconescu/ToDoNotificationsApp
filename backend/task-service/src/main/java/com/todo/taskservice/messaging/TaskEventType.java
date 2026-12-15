package com.todo.taskservice.messaging;

public enum TaskEventType {
    TASK_CREATED("task.created"),
    TASK_UPDATED("task.updated"),
    TASK_COMPLETED("task.completed"),
    TASK_DELETED("task.deleted");

    /** RabbitMQ routing key for this event. */
    private final String routingKey;

    TaskEventType(String routingKey) {
        this.routingKey = routingKey;
    }

    public String routingKey() {
        return routingKey;
    }
}
