package com.todo.taskservice.web;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * Placeholder: internal task API (called only by the gateway).
 * TODO: POST /tasks (create: call FaaS for priority, persist, publish events),
 *       GET /tasks, PATCH /tasks/{id}/complete.
 */
@RestController
@RequestMapping("/tasks")
public class TaskController {

    @GetMapping
    public List<Object> list() {
        return List.of();
    }
}
