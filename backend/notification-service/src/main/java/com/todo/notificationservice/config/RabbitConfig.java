package com.todo.notificationservice.config;

import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.support.converter.JacksonJsonMessageConverter;
import org.springframework.amqp.support.converter.MessageConverter;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** The consumer owns its queue: notifications.queue bound to exchange task.notifications with key task.# */
@Configuration
public class RabbitConfig {

    @Bean
    TopicExchange taskNotificationsExchange(@Value("${app.rabbitmq.exchange}") String name) {
        return new TopicExchange(name, true, false);
    }

    @Bean
    Queue notificationsQueue(@Value("${app.rabbitmq.queue}") String name) {
        return new Queue(name, true);
    }

    @Bean
    Binding notificationsBinding(Queue notificationsQueue, TopicExchange taskNotificationsExchange,
                                 @Value("${app.rabbitmq.binding-key}") String bindingKey) {
        return BindingBuilder.bind(notificationsQueue).to(taskNotificationsExchange).with(bindingKey);
    }

    /** JSON payloads; the target type is inferred from the @RabbitListener method parameter. */
    @Bean
    MessageConverter jsonMessageConverter() {
        return new JacksonJsonMessageConverter();
    }
}
