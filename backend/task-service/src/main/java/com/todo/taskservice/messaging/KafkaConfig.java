package com.todo.taskservice.messaging;

import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.common.config.TopicConfig;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;

@Configuration
public class KafkaConfig {

    /**
     * task-events: 3 partitions, replication 1 (single broker). Retention is unlimited because the log is the
     * source of truth that stats-service replays to rebuild its state.
     */
    @Bean
    NewTopic taskEventsTopic(@Value("${app.kafka.topic}") String name, @Value("${app.kafka.partitions}") int partitions) {
        return TopicBuilder.name(name)
                .partitions(partitions)
                .replicas(1)
                .config(TopicConfig.RETENTION_MS_CONFIG, "-1")
                .build();
    }
}
