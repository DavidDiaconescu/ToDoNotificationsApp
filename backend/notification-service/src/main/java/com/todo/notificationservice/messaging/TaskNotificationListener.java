package com.todo.notificationservice.messaging;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Component;

/** RabbitMQ -> WebSocket bridge: each task notification is pushed to the owner's STOMP topic. */
@Slf4j
@Component
@RequiredArgsConstructor
public class TaskNotificationListener {

    public static final String USER_TOPIC_PREFIX = "/topic/notifications/";

    private final SimpMessagingTemplate messagingTemplate;

    @RabbitListener(queues = "${app.rabbitmq.queue}")
    public void onNotification(TaskNotification notification) {
        log.info("Pushing {} for task {} to user {}", notification.type(), notification.taskId(), notification.userId());
        messagingTemplate.convertAndSend(USER_TOPIC_PREFIX + notification.userId(), notification);
    }
}
