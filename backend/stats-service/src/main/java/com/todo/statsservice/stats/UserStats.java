package com.todo.statsservice.stats;

import java.util.HashMap;
import java.util.Map;

/** Mutable per-user state built from the event log. Accessed only while holding the StatsStore lock. */
class UserStats {

    long created;
    long completed;
    long deleted;
    /** Live (not deleted) tasks: taskId -> state, needed to keep "active" and "byPriority" correct. */
    final Map<Long, TaskState> tasks = new HashMap<>();

    static final class TaskState {
        String priority;
        boolean completed;

        TaskState(String priority) {
            this.priority = priority;
        }
    }
}
