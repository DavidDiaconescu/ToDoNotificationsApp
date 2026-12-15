package com.todo.gateway.client;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;

@Component
public class StatsServiceClient extends ServiceClientSupport {

    public StatsServiceClient(@Value("${services.stats.url}") String baseUrl) {
        super(baseUrl);
    }

    public ResponseEntity<byte[]> statsFor(Long userId) {
        return forward(HttpMethod.GET, "/stats/" + userId, userId, null);
    }
}
