package com.todo.taskservice.web;

import com.todo.taskservice.dto.TaskRequest;
import com.todo.taskservice.dto.TaskResponse;
import com.todo.taskservice.service.TaskService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * Internal API, only reachable from the gateway (nginx does not route to it).
 * The gateway has already validated the JWT and passes the user id in X-User-Id.
 */
@RestController
@RequestMapping("/tasks")
@RequiredArgsConstructor
public class TaskController {

    static final String USER_HEADER = "X-User-Id";

    private final TaskService service;

    @GetMapping
    public List<TaskResponse> list(@RequestHeader(USER_HEADER) Long userId) {
        return service.findAll(userId);
    }

    @GetMapping("/{id}")
    public TaskResponse get(@RequestHeader(USER_HEADER) Long userId, @PathVariable Long id) {
        return service.findOne(userId, id);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public TaskResponse create(@RequestHeader(USER_HEADER) Long userId, @Valid @RequestBody TaskRequest request) {
        return service.create(userId, request);
    }

    @PutMapping("/{id}")
    public TaskResponse update(@RequestHeader(USER_HEADER) Long userId, @PathVariable Long id,
                               @Valid @RequestBody TaskRequest request) {
        return service.update(userId, id, request);
    }

    @PatchMapping("/{id}/complete")
    public TaskResponse complete(@RequestHeader(USER_HEADER) Long userId, @PathVariable Long id) {
        return service.complete(userId, id);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@RequestHeader(USER_HEADER) Long userId, @PathVariable Long id) {
        service.delete(userId, id);
    }
}
