package com.todo.gateway.client;

import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

import java.net.http.HttpClient;
import java.time.Duration;

/**
 * Forwards a request to an internal microservice and returns its response unchanged
 * (status code, content type and body), so errors such as 400/404 propagate to the caller.
 *
 * Trust boundary: the downstream request is built from scratch, so no client header is ever copied.
 * X-User-Id is set here from the verified JWT principal; a forged X-User-Id sent by the browser never
 * reaches task-service or stats-service. Internal services trust this header only because nginx does
 * not route to them: the gateway is their only HTTP caller.
 */
public abstract class ServiceClientSupport {

    public static final String USER_HEADER = "X-User-Id";

    private final RestClient restClient;

    protected ServiceClientSupport(String baseUrl) {
        // JDK HttpClient (unlike HttpURLConnection) supports PATCH
        var httpClient = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();
        var requestFactory = new JdkClientHttpRequestFactory(httpClient);
        requestFactory.setReadTimeout(Duration.ofSeconds(10));
        this.restClient = RestClient.builder().baseUrl(baseUrl).requestFactory(requestFactory).build();
    }

    protected ResponseEntity<byte[]> forward(HttpMethod method, String path, Long userId, byte[] body) {
        RestClient.RequestBodySpec request = restClient.method(method).uri(path)
                .header(USER_HEADER, String.valueOf(userId));
        if (method == HttpMethod.POST || method == HttpMethod.PUT) {
            // always JSON, even when the client sent no body -> task-service answers a proper 400
            request.contentType(MediaType.APPLICATION_JSON).body(body == null ? new byte[0] : body);
        }
        return request.exchange((req, res) -> {
            var response = ResponseEntity.status(res.getStatusCode());
            if (res.getHeaders().getContentType() != null) {
                response.contentType(res.getHeaders().getContentType());
            }
            return response.body(res.getBody().readAllBytes());
        });
    }
}
