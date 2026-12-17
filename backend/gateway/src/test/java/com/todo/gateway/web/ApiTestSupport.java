package com.todo.gateway.web;

import com.jayway.jsonpath.JsonPath;
import com.todo.gateway.client.StatsServiceClient;
import com.todo.gateway.client.TaskServiceClient;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Shared setup for the gateway's MockMvc tests: real security filter chain, in-memory H2 ("test" profile).
 * The internal services are replaced by mocks, so the tests can check exactly which user id the gateway
 * forwards downstream.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
public abstract class ApiTestSupport {

    protected static final String PASSWORD = "secret123";

    @Autowired
    protected MockMvc mvc;

    @MockitoBean
    protected TaskServiceClient taskService;

    @MockitoBean
    protected StatsServiceClient statsService;

    @BeforeEach
    void stubInternalServices() {
        when(taskService.call(any(), anyString(), anyLong(), any()))
                .thenReturn(ResponseEntity.ok().contentType(MediaType.APPLICATION_JSON)
                        .body("[]".getBytes(StandardCharsets.UTF_8)));
    }

    /** A registered user and the token returned by registration. */
    protected record TestUser(long id, String username, String token) {
        public String bearer() {
            return "Bearer " + token;
        }
    }

    /** Unique username per call so tests do not depend on each other. */
    protected static String uniqueUsername(String prefix) {
        return prefix + "_" + UUID.randomUUID().toString().substring(0, 8);
    }

    protected static String json(String username, String password) {
        return """
                {"username": "%s", "password": "%s"}""".formatted(username, password);
    }

    protected ResultActions postJson(String url, String body) throws Exception {
        return mvc.perform(post(url).contentType(MediaType.APPLICATION_JSON).content(body));
    }

    /** Registers a new user and returns its id and token. */
    protected TestUser registerUser(String prefix) throws Exception {
        String username = uniqueUsername(prefix);
        String body = postJson("/api/auth/register", json(username, PASSWORD))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        long id = ((Number) JsonPath.read(body, "$.user.id")).longValue();
        return new TestUser(id, username, JsonPath.read(body, "$.token"));
    }
}
