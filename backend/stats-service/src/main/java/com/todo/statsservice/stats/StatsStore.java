package com.todo.statsservice.stats;

import com.todo.statsservice.messaging.TaskEvent;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

/** In-memory statistics, rebuilt from Kafka on every start. */
@Slf4j
@Component
public class StatsStore {

    private final Map<Long, UserStats> users = new HashMap<>();
    /** Last applied offset per partition: replaying an event twice (e.g. after a rebalance) is ignored. */
    private final Map<Integer, Long> appliedOffsets = new HashMap<>();

    public synchronized void apply(int partition, long offset, TaskEvent event) {
        if (offset <= appliedOffsets.getOrDefault(partition, -1L)) {
            return;
        }
        appliedOffsets.put(partition, offset);

        UserStats stats = users.computeIfAbsent(event.userId(), id -> new UserStats());
        switch (event.eventType()) {
            case "TASK_CREATED" -> {
                stats.created++;
                stats.tasks.put(event.taskId(), new UserStats.TaskState(event.priority()));
            }
            case "TASK_UPDATED" -> {
                UserStats.TaskState task = stats.tasks.get(event.taskId());
                if (task != null) {
                    task.priority = event.priority();
                }
            }
            case "TASK_COMPLETED" -> {
                UserStats.TaskState task = stats.tasks.get(event.taskId());
                if (task != null && !task.completed) {
                    task.completed = true;
                    stats.completed++;
                }
            }
            case "TASK_DELETED" -> {
                if (stats.tasks.remove(event.taskId()) != null) {
                    stats.deleted++;
                }
            }
            default -> log.warn("Unknown event type {}", event.eventType());
        }
    }

    public synchronized StatsResponse forUser(Long userId) {
        UserStats stats = users.getOrDefault(userId, new UserStats());
        Map<String, Long> byPriority = new LinkedHashMap<>();
        byPriority.put("HIGH", 0L);
        byPriority.put("MEDIUM", 0L);
        byPriority.put("LOW", 0L);
        long active = 0;
        for (UserStats.TaskState task : stats.tasks.values()) {
            if (!task.completed) {
                active++;
                byPriority.merge(task.priority, 1L, Long::sum);
            }
        }
        return new StatsResponse(userId, stats.created, stats.completed, stats.deleted, active, byPriority);
    }
}
