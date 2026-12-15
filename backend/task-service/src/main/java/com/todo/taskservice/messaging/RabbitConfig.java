package com.todo.taskservice.messaging;

import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.support.converter.JacksonJsonMessageConverter;
import org.springframework.amqp.support.converter.MessageConverter;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * The producer only declares the exchange. Consumers (notification-service) declare and bind their own queues,
 * so new consumers can be added without changing task-service.
 */
@Configuration
public class RabbitConfig {

    @Bean
    TopicExchange taskNotificationsExchange(@Value("${app.rabbitmq.exchange}") String name) {
        return new TopicExchange(name, true, false);
    }

    /** Send messages as JSON instead of Java serialization. Picked up by the auto-configured RabbitTemplate. */
    @Bean
    MessageConverter jsonMessageConverter() {
        return new JacksonJsonMessageConverter();
    }
}
