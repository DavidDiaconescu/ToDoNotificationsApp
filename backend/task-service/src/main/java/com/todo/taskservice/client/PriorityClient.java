package com.todo.taskservice.client;

import com.todo.taskservice.domain.Priority;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.util.UriComponentsBuilder;

import java.net.URI;
import java.net.http.HttpClient;
import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneOffset;

/**
 * Calls the serverless function (Azure Functions) computePriority(deadline).
 * The function is a non-critical dependency: on any failure or after a 2s timeout we fall back to LOW,
 * so creating a task never fails because the FaaS is down.
 */
@Slf4j
@Component
public class PriorityClient {

    private static final Duration TIMEOUT = Duration.ofSeconds(2);

    private final RestClient restClient;
    private final String functionUrl;

    public PriorityClient(@Value("${function.priority.url}") String functionUrl) {
        this.functionUrl = functionUrl;
        var requestFactory = new JdkClientHttpRequestFactory(HttpClient.newBuilder().connectTimeout(TIMEOUT).build());
        requestFactory.setReadTimeout(TIMEOUT);
        this.restClient = RestClient.builder().requestFactory(requestFactory).build();
    }

    public Priority computePriority(LocalDate deadline) {
        if (deadline == null) {
            return Priority.LOW;
        }
        // A task is due at the end of its deadline day (UTC).
        String deadlineIso = deadline.atTime(23, 59, 59).toInstant(ZoneOffset.UTC).toString();
        URI uri = UriComponentsBuilder.fromUriString(functionUrl).queryParam("deadline", deadlineIso).build().toUri();
        try {
            PriorityResponse response = restClient.get().uri(uri).retrieve().body(PriorityResponse.class);
            return Priority.valueOf(response.priority());
        } catch (Exception e) {
            log.warn("Priority function unavailable ({}), falling back to LOW: {}", functionUrl, e.getMessage());
            return Priority.LOW;
        }
    }

    record PriorityResponse(String deadline, String priority) {
    }
}
