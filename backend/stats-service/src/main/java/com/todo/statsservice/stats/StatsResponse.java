package com.todo.statsservice.stats;

import java.util.Map;

/**
 * created/completed/deleted count events; active = live tasks not completed yet;
 * byPriority = active tasks per priority.
 */
public record StatsResponse(Long userId, long created, long completed, long deleted, long active,
                            Map<String, Long> byPriority) {
}
