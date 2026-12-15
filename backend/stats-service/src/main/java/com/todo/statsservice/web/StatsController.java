package com.todo.statsservice.web;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * Placeholder: internal stats API (called only by the gateway).
 * TODO: return real counters maintained by the Kafka consumer.
 */
@RestController
public class StatsController {

    @GetMapping("/stats")
    public Map<String, Long> stats() {
        return Map.of("created", 0L, "completed", 0L);
    }
}
