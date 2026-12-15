package com.todo.gateway.client;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;

@Component
public class TaskServiceClient extends ServiceClientSupport {

    public TaskServiceClient(@Value("${services.task.url}") String baseUrl) {
        super(baseUrl);
    }

    public ResponseEntity<byte[]> call(HttpMethod method, String path, Long userId, byte[] body) {
        return forward(method, "/tasks" + path, userId, body);
    }
}
