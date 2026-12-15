package com.todo.statsservice.messaging;

import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.common.config.TopicConfig;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;

/** Same declaration as in task-service: whichever service starts first creates the topic (idempotent). */
@Configuration
public class KafkaTopicConfig {

    @Bean
    NewTopic taskEventsTopic(@Value("${app.kafka.topic}") String name, @Value("${app.kafka.partitions}") int partitions) {
        return TopicBuilder.name(name).partitions(partitions).replicas(1)
                .config(TopicConfig.RETENTION_MS_CONFIG, "-1")
                .build();
    }
}
