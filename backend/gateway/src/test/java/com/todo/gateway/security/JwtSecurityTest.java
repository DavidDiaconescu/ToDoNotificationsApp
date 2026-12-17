package com.todo.gateway.security;

import com.todo.gateway.web.ApiTestSupport;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** End-to-end checks of the JWT protection through the gateway's real filter chain. */
class JwtSecurityTest extends ApiTestSupport {

    private static final String AUTH = HttpHeaders.AUTHORIZATION;

    @Autowired
    JwtProperties jwtProperties;

    @Test
    void noTokenReturns401ProblemWithWwwAuthenticate() throws Exception {
        mvc.perform(get("/api/tasks"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, "Bearer"))
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.title").value("Unauthorized"))
                .andExpect(jsonPath("$.instance").value("/api/tasks"));
        verify(taskService, never()).call(any(), anyString(), anyLong(), any());
    }

    @Test
    void malformedTokenReturns401() throws Exception {
        mvc.perform(get("/api/tasks").header(AUTH, "Bearer not-a-jwt"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, "Bearer error=\"invalid_token\""));
    }

    @Test
    void tamperedSignatureReturns401() throws Exception {
        TestUser user = registerUser("tamper");
        String token = user.token();
        char last = token.charAt(token.length() - 1);
        String tampered = token.substring(0, token.length() - 1) + (last == 'A' ? 'B' : 'A');

        mvc.perform(get("/api/tasks").header(AUTH, "Bearer " + tampered))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, "Bearer error=\"invalid_token\""));
    }

    @Test
    void tokenSignedWithAnotherKeyReturns401() throws Exception {
        TestUser user = registerUser("otherkey");
        JwtProperties otherKey = new JwtProperties(
                "b3RoZXItc2VjcmV0LW9mLWF0LWxlYXN0LTMyLWJ5dGVzLWxvbmctMTIzNDU2Nzg=", Duration.ofMinutes(60));
        String forged = new JwtService(otherKey, Clock.systemUTC()).issue(user.id(), user.username()).token();

        mvc.perform(get("/api/tasks").header(AUTH, "Bearer " + forged))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void expiredTokenReturns401() throws Exception {
        TestUser user = registerUser("expired");
        // Same key, but issued two hours ago with a 60-minute lifetime. No sleeping needed.
        Clock twoHoursAgo = Clock.fixed(Instant.now().minus(Duration.ofHours(2)), ZoneOffset.UTC);
        String expired = new JwtService(jwtProperties, twoHoursAgo).issue(user.id(), user.username()).token();

        mvc.perform(get("/api/tasks").header(AUTH, "Bearer " + expired))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, "Bearer error=\"invalid_token\""));
    }

    @Test
    void validTokenReturns200AndForwardsTheTokensUserId() throws Exception {
        TestUser user = registerUser("valid");
        mvc.perform(get("/api/tasks").header(AUTH, user.bearer()))
                .andExpect(status().isOk());
        verify(taskService).call(eq(HttpMethod.GET), eq(""), eq(user.id()), any());
    }

    @Test
    void publicEndpointsWorkWithoutTokenAndIgnoreBadTokens() throws Exception {
        mvc.perform(get("/api/ping"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ok"))
                .andExpect(jsonPath("$.instance").exists());
        mvc.perform(get("/api/ping").header(AUTH, "Bearer garbage"))
                .andExpect(status().isOk());
        mvc.perform(get("/actuator/health"))
                .andExpect(status().isOk());
    }

    @Test
    void forgedUserIdHeaderIsIgnored() throws Exception {
        TestUser alice = registerUser("alice");
        TestUser bob = registerUser("bob");

        // Without a token the forged header gets nothing at all...
        mvc.perform(get("/api/tasks").header("X-User-Id", bob.id()))
                .andExpect(status().isUnauthorized());

        // ...and with Alice's token the gateway forwards Alice's id (from the JWT), never Bob's.
        mvc.perform(get("/api/tasks").header(AUTH, alice.bearer()).header("X-User-Id", bob.id()))
                .andExpect(status().isOk());
        verify(taskService).call(eq(HttpMethod.GET), eq(""), eq(alice.id()), any());
        verify(taskService, never()).call(any(), anyString(), eq(bob.id()), any());
    }
}
