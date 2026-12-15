package com.todo.gateway.web;

import com.todo.gateway.client.TaskServiceClient;
import com.todo.gateway.security.AuthenticatedUser;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Public, JWT-protected task API. Mirrors task-service's internal API: the user id comes from the
 * validated JWT (never from the client) and is forwarded as X-User-Id. Validation happens in task-service.
 */
@RestController
@RequestMapping("/api/tasks")
@RequiredArgsConstructor
public class TaskApiController {

    private final TaskServiceClient tasks;

    @GetMapping
    public ResponseEntity<byte[]> list(@AuthenticationPrincipal AuthenticatedUser user) {
        return tasks.call(HttpMethod.GET, "", user.userId(), null);
    }

    @GetMapping("/{id}")
    public ResponseEntity<byte[]> get(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable Long id) {
        return tasks.call(HttpMethod.GET, "/" + id, user.userId(), null);
    }

    @PostMapping
    public ResponseEntity<byte[]> create(@AuthenticationPrincipal AuthenticatedUser user,
                                         @RequestBody(required = false) byte[] body) {
        return tasks.call(HttpMethod.POST, "", user.userId(), body);
    }

    @PutMapping("/{id}")
    public ResponseEntity<byte[]> update(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable Long id,
                                         @RequestBody(required = false) byte[] body) {
        return tasks.call(HttpMethod.PUT, "/" + id, user.userId(), body);
    }

    @PatchMapping("/{id}/complete")
    public ResponseEntity<byte[]> complete(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable Long id) {
        return tasks.call(HttpMethod.PATCH, "/" + id + "/complete", user.userId(), null);
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<byte[]> delete(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable Long id) {
        return tasks.call(HttpMethod.DELETE, "/" + id, user.userId(), null);
    }
}
