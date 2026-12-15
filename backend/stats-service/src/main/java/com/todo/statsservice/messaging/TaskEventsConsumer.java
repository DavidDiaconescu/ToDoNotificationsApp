package com.todo.statsservice.messaging;

import com.todo.statsservice.stats.StatsStore;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.common.TopicPartition;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.listener.ConsumerSeekAware;
import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * Why event streaming (Kafka) and not a queue here: the counters are kept only in memory, and Kafka keeps the
 * full ordered history of task events. Every time partitions are assigned (e.g. after a restart) we seek to the
 * beginning and replay the log, so the state is rebuilt from the events - no database needed.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class TaskEventsConsumer implements ConsumerSeekAware {

    private final StatsStore store;

    @Override
    public void onPartitionsAssigned(Map<TopicPartition, Long> assignments, ConsumerSeekCallback callback) {
        log.info("Partitions assigned {} -> replaying task-events from the beginning", assignments.keySet());
        callback.seekToBeginning(assignments.keySet());
    }

    @KafkaListener(topics = "${app.kafka.topic}")
    public void onEvent(ConsumerRecord<String, TaskEvent> record) {
        if (record.value() == null) {
            return; // malformed record (see ErrorHandlingDeserializer)
        }
        store.apply(record.partition(), record.offset(), record.value());
    }
}
