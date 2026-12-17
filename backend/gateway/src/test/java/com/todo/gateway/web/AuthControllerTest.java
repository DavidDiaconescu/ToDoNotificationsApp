package com.todo.gateway.web;

import com.todo.gateway.user.AppUserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.matchesPattern;
import static org.hamcrest.Matchers.notNullValue;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class AuthControllerTest extends ApiTestSupport {

    private static final String JWT_PATTERN = "^[A-Za-z0-9_-]+\\.[A-Za-z0-9_-]+\\.[A-Za-z0-9_-]+$";

    @Autowired
    AppUserRepository userRepository;

    @Autowired
    PasswordEncoder passwordEncoder;

    @Test
    void registerReturnsTokenAndUserWithoutPassword() throws Exception {
        String username = uniqueUsername("alice");
        postJson("/api/auth/register", json(username, PASSWORD))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.token").value(matchesPattern(JWT_PATTERN)))
                .andExpect(jsonPath("$.tokenType").value("Bearer"))
                .andExpect(jsonPath("$.expiresIn").value(3600))
                .andExpect(jsonPath("$.user.id").value(notNullValue()))
                .andExpect(jsonPath("$.user.username").value(username))
                .andExpect(jsonPath("$.user.password").doesNotExist())
                .andExpect(jsonPath("$.password").doesNotExist());
    }

    @Test
    void passwordIsStoredAsBcryptHash() throws Exception {
        String username = uniqueUsername("hash");
        postJson("/api/auth/register", json(username, PASSWORD)).andExpect(status().isCreated());

        String stored = userRepository.findByUsername(username).orElseThrow().getPasswordHash();
        assertThat(stored).isNotEqualTo(PASSWORD).startsWith("$2a$10$").hasSize(60);
        assertThat(passwordEncoder.matches(PASSWORD, stored)).isTrue();
    }

    @Test
    void registerWithTakenUsernameReturns409() throws Exception {
        String username = uniqueUsername("bob");
        postJson("/api/auth/register", json(username, PASSWORD)).andExpect(status().isCreated());

        postJson("/api/auth/register", json(username, "other123"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409));
    }

    @Test
    void loginWithCorrectPasswordReturnsToken() throws Exception {
        TestUser user = registerUser("carol");

        postJson("/api/auth/login", json(user.username(), PASSWORD))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.token").value(matchesPattern(JWT_PATTERN)))
                .andExpect(jsonPath("$.tokenType").value("Bearer"))
                .andExpect(jsonPath("$.expiresIn").value(3600))
                .andExpect(jsonPath("$.user.id").value(user.id()))
                .andExpect(jsonPath("$.user.username").value(user.username()));
    }

    @Test
    void wrongPasswordAndUnknownUserGiveTheSame401() throws Exception {
        TestUser user = registerUser("dave");

        String wrongPassword = postJson("/api/auth/login", json(user.username(), "wrong-password"))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(header().doesNotExist(HttpHeaders.WWW_AUTHENTICATE))
                .andReturn().getResponse().getContentAsString();
        String unknownUser = postJson("/api/auth/login", json(uniqueUsername("ghost"), "wrong-password"))
                .andExpect(status().isUnauthorized())
                .andReturn().getResponse().getContentAsString();

        assertThat(unknownUser).isEqualTo(wrongPassword).contains("Invalid username or password");
    }

    @Test
    void loginWithBlankFieldsReturns400() throws Exception {
        postJson("/api/auth/login", json("", ""))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.username").exists());
    }
}
