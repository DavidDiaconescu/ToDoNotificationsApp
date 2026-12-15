package com.todo.gateway.web;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * Placeholder: secured public API that the web app calls.
 * TODO: /api/tasks/** -> forward to task-service (services.task.url) via RestClient,
 *       /api/stats    -> forward to stats-service (services.stats.url).
 */
@RestController
@RequestMapping("/api")
public class TaskApiController {

    @GetMapping({"/tasks", "/stats"})
    public ResponseEntity<Map<String, String>> notImplemented() {
        return ResponseEntity.status(HttpStatus.NOT_IMPLEMENTED).body(Map.of("error", "not implemented yet"));
    }
}
