# Spring Boot implementation (Java 17, Maven, Boot 4.2, Spring Security 7.2, jjwt 0.13)

Contents: package layout · dependencies · configuration · security classes · changes to existing classes · frontend · tests · what to verify first

Base package below is `com.example.todo` (the skeleton app in `skeleton-app.md`); replace it with the project's base package. The new classes live in a `security` subpackage.

**Provenance.** Every code block in this file was copied from a working tree in which it was compiled and tested against the skeleton app: `./mvnw -q verify` ran 27 tests with 0 failures (Java 17.0.18, Spring Boot 4.2.0, Spring Security 7.2.0, jjwt 0.13.0), and `npm run build` and `npm run lint` passed (Vite 8.4, React 19.3, TypeScript 7.0). In another project, treat your own first `./mvnw verify` as the real check.

## Package layout

```
backend/src/main/java/com/example/todo/
    security/
        JwtProperties.java             NEW   app.jwt.* settings, validated at startup
        JwtService.java                NEW   issue + verify tokens (jjwt)
        AuthenticatedUser.java         NEW   the principal (id, username)
        JwtAuthenticationFilter.java   NEW   Bearer header -> SecurityContext
        ProblemResponseWriter.java     NEW   RFC 9457 body for security errors
        RestAuthenticationEntryPoint.java  NEW   401 + WWW-Authenticate
        RestAccessDeniedHandler.java   NEW   403
        SecurityConfig.java            NEW   SecurityFilterChain, PasswordEncoder, Clock
    dto/AuthResponse.java              NEW   {token, tokenType, expiresIn, user}
    dto/LoginResponse.java             DELETED (replaced by AuthResponse)
    entity/AppUser.java                CHANGED comment only: password now holds a BCrypt hash
    service/AuthService.java           CHANGED BCrypt, tokens, uniform 401
    controller/AuthController.java     CHANGED returns AuthResponse
    controller/TodoController.java     CHANGED @AuthenticationPrincipal instead of X-User-Id
backend/src/main/resources/application.properties        CHANGED
backend/src/test/resources/application-test.properties   CHANGED
backend/src/test/java/com/example/todo/
    controller/ApiTestSupport.java     CHANGED registers users and keeps their tokens
    controller/AuthControllerTest.java CHANGED
    controller/TodoControllerTest.java CHANGED Bearer instead of X-User-Id
    controller/KnownVulnerabilitiesTest.java  DELETED (replaced, see JwtSecurityTest)
    security/JwtSecurityTest.java      NEW
    security/JwtServiceTest.java       NEW
frontend/src/session.ts                CHANGED stores token + expiry
frontend/src/api.ts                    CHANGED Authorization header, logout on 401
frontend/src/pages/LoginPage.tsx       CHANGED saves the token
frontend/src/pages/RegisterPage.tsx    CHANGED reads result.user
frontend/src/components/ProtectedRoute.tsx  CHANGED comment only
```

Unchanged: `TodoService`, repositories, entities' mappings, `GlobalExceptionHandler`, `PublicController`, all other DTOs, the other frontend components.

## Dependencies

Add to `backend/pom.xml`. The jjwt version is not managed by the Boot BOM, so pin it in a property. `jjwt-impl` and `jjwt-jackson` are runtime-only: code compiles against `jjwt-api` alone.

```xml
<properties>
    <java.version>17</java.version>
    <jjwt.version>0.13.0</jjwt.version>
</properties>
```

```xml
<dependency>
    <groupId>org.springframework.boot</groupId>
    <artifactId>spring-boot-starter-security</artifactId>
</dependency>
<dependency>
    <groupId>io.jsonwebtoken</groupId>
    <artifactId>jjwt-api</artifactId>
    <version>${jjwt.version}</version>
</dependency>
<dependency>
    <groupId>io.jsonwebtoken</groupId>
    <artifactId>jjwt-impl</artifactId>
    <version>${jjwt.version}</version>
    <scope>runtime</scope>
</dependency>
<dependency>
    <groupId>io.jsonwebtoken</groupId>
    <artifactId>jjwt-jackson</artifactId>
    <version>${jjwt.version}</version>
    <scope>runtime</scope>
</dependency>

<!-- test scope -->
<dependency>
    <groupId>org.springframework.boot</groupId>
    <artifactId>spring-boot-starter-security-test</artifactId>
    <scope>test</scope>
</dependency>
```

`jjwt-jackson` uses **Jackson 2** (`com.fasterxml.jackson`); Boot 4 itself uses Jackson 3 (`tools.jackson`). Both coexist because their packages differ, and Boot 4 still manages Jackson 2 versions (2.21.8 in Boot 4.2.0). Do not "fix" this by excluding Jackson 2.

## Configuration

### application.properties (complete file after the change)

```properties
spring.application.name=todo-api
server.port=8080

# H2 file database (relative to the working directory, i.e. backend/data/todo-db.mv.db).
spring.datasource.url=jdbc:h2:file:./data/todo-db
spring.datasource.username=sa
spring.datasource.password=

spring.jpa.hibernate.ddl-auto=update
spring.jpa.open-in-view=false

# H2 console is a dev tool that gives direct database access: disabled.
spring.h2.console.enabled=false

# JWT. Production: set JWT_SECRET to a random base64 value of at least 32 bytes,
# e.g. `openssl rand -base64 48`. The default below is for local development only;
# the application logs a warning when it is used.
app.jwt.secret=${JWT_SECRET:ZGV2LW9ubHktand0LXNlY3JldC1ETy1OT1QtVVNFLUlOLVBST0RVQ1RJT04hIQ==}
app.jwt.expiration=${JWT_EXPIRATION:60m}
```

Generate a production secret with `openssl rand -base64 48` and export it as `JWT_SECRET`. If the value is missing, not base64, or shorter than 32 bytes after decoding, the application refuses to start (see `JwtProperties`).

### application-test.properties

```properties
# Tests use an isolated in-memory database instead of the file database.
spring.datasource.url=jdbc:h2:mem:todo-test;DB_CLOSE_DELAY=-1
spring.jpa.hibernate.ddl-auto=create-drop
spring.h2.console.enabled=false

# Test-only signing key (base64 of 48 bytes); never reuse it anywhere else.
app.jwt.secret=dGVzdC1vbmx5LXNpZ25pbmcta2V5LWZvci1qd3QtdGVzdHMtMDEyMzQ1Njc4OWFi
app.jwt.expiration=60m
```

## Security classes

### JwtProperties.java

Validation happens in the record's compact constructor, so a bad secret stops the application at startup instead of failing on the first request.

```java
package com.example.todo.security;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;
import java.util.Base64;

/**
 * JWT settings bound from {@code app.jwt.*}. Validated in the constructor, so a missing,
 * non-base64 or too-short secret stops the application at startup (fail fast).
 *
 * @param secret     base64-encoded HMAC key; at least 32 bytes (256 bits) after decoding, as HS256 requires
 * @param expiration token lifetime, e.g. {@code 60m}
 */
@ConfigurationProperties(prefix = "app.jwt")
public record JwtProperties(String secret, Duration expiration) {

    /** The development default from application.properties; used only to log a warning. */
    public static final String DEV_ONLY_SECRET = "ZGV2LW9ubHktand0LXNlY3JldC1ETy1OT1QtVVNFLUlOLVBST0RVQ1RJT04hIQ==";

    static final int MIN_SECRET_BYTES = 32;

    public JwtProperties {
        if (secret == null || secret.isBlank()) {
            throw new IllegalArgumentException("app.jwt.secret (env JWT_SECRET) must be set");
        }
        byte[] key;
        try {
            key = Base64.getDecoder().decode(secret.trim());
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("app.jwt.secret must be base64-encoded", e);
        }
        if (key.length < MIN_SECRET_BYTES) {
            throw new IllegalArgumentException("app.jwt.secret must decode to at least " + MIN_SECRET_BYTES
                    + " bytes (256 bits) for HS256, got " + key.length);
        }
        if (expiration == null || expiration.isZero() || expiration.isNegative()) {
            throw new IllegalArgumentException("app.jwt.expiration must be a positive duration");
        }
        secret = secret.trim();
    }

    public byte[] secretBytes() {
        return Base64.getDecoder().decode(secret);
    }
}
```

### AuthenticatedUser.java

```java
package com.example.todo.security;

/**
 * The authenticated principal, built only from a verified token's claims.
 * Controllers receive it with {@code @AuthenticationPrincipal AuthenticatedUser user}.
 */
public record AuthenticatedUser(Long id, String username) {
}
```

### JwtService.java

`verifyWith(key)` + `parseSignedClaims(...)` is what makes the signature mandatory: an unsigned token (`alg: none`) or one signed with another key throws. The parser uses the injected `Clock`, so tests can produce expired tokens without sleeping.

```java
package com.example.todo.security;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.JwtParser;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import java.time.Clock;
import java.time.Instant;
import java.util.Date;

/** Issues and verifies HS256-signed JWTs. Never logs token values. */
@Service
public class JwtService {

    private static final Logger log = LoggerFactory.getLogger(JwtService.class);
    static final String USERNAME_CLAIM = "username";

    private final JwtProperties properties;
    private final Clock clock;
    private final SecretKey key;
    private final JwtParser parser;

    public JwtService(JwtProperties properties, Clock clock) {
        this.properties = properties;
        this.clock = clock;
        this.key = Keys.hmacShaKeyFor(properties.secretBytes());
        this.parser = Jwts.parser()
                .verifyWith(key)                                 // signature required and checked; alg "none" rejected
                .clock(() -> Date.from(clock.instant()))         // injectable time, so expiry is testable
                .build();
        if (JwtProperties.DEV_ONLY_SECRET.equals(properties.secret())) {
            log.warn("Using the development JWT secret. Set JWT_SECRET before deploying.");
        }
    }

    /** A signed token plus its lifetime in seconds. */
    public record IssuedToken(String token, long expiresInSeconds) {
    }

    public IssuedToken issue(Long userId, String username) {
        Instant now = clock.instant();
        Instant expiresAt = now.plus(properties.expiration());
        String token = Jwts.builder()
                .subject(String.valueOf(userId))
                .claim(USERNAME_CLAIM, username)
                .issuedAt(Date.from(now))
                .expiration(Date.from(expiresAt))
                .signWith(key, Jwts.SIG.HS256)
                .compact();
        return new IssuedToken(token, properties.expiration().toSeconds());
    }

    /**
     * Verifies signature and expiry and returns the principal.
     *
     * @throws JwtException if the token is malformed, tampered with, expired or not signed with our key
     */
    public AuthenticatedUser verify(String token) {
        Claims claims = parser.parseSignedClaims(token).getPayload();
        Long userId;
        try {
            userId = Long.valueOf(claims.getSubject());
        } catch (NumberFormatException e) {
            throw new JwtException("Token subject is not a user id");
        }
        return new AuthenticatedUser(userId, claims.get(USERNAME_CLAIM, String.class));
    }
}
```

### JwtAuthenticationFilter.java

```java
package com.example.todo.security;

import io.jsonwebtoken.JwtException;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpHeaders;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.List;

/**
 * Reads {@code Authorization: Bearer <token>}, verifies it and, if valid, puts an authenticated
 * {@link AuthenticatedUser} into the SecurityContext. It never rejects a request itself:
 * authorization rules in SecurityConfig decide, and the entry point produces the 401.
 * Not a Spring bean on purpose (a @Component filter would also be registered as a servlet filter).
 */
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    /** Request attribute telling the entry point that a token was present but invalid. */
    static final String INVALID_TOKEN_ATTRIBUTE = JwtAuthenticationFilter.class.getName() + ".INVALID_TOKEN";
    private static final String BEARER_PREFIX = "Bearer ";

    private final JwtService jwtService;

    public JwtAuthenticationFilter(JwtService jwtService) {
        this.jwtService = jwtService;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        // Public routes ignore tokens entirely, so a stale token never breaks login or ping.
        String path = request.getServletPath();
        return path.startsWith("/api/public/") || path.startsWith("/api/auth/");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String header = request.getHeader(HttpHeaders.AUTHORIZATION);
        if (header != null && header.regionMatches(true, 0, BEARER_PREFIX, 0, BEARER_PREFIX.length())) {
            String token = header.substring(BEARER_PREFIX.length()).trim();
            try {
                AuthenticatedUser user = jwtService.verify(token);
                var authentication = UsernamePasswordAuthenticationToken.authenticated(user, null, List.of());
                SecurityContext context = SecurityContextHolder.createEmptyContext();
                context.setAuthentication(authentication);
                SecurityContextHolder.setContext(context);
            } catch (JwtException | IllegalArgumentException e) {
                SecurityContextHolder.clearContext();
                request.setAttribute(INVALID_TOKEN_ATTRIBUTE, Boolean.TRUE);
            }
        }
        chain.doFilter(request, response);
    }
}
```

### ProblemResponseWriter.java

Security errors happen in the filter chain, before Spring MVC, so `@RestControllerAdvice` never sees them. This writer produces the same JSON shape as the existing `GlobalExceptionHandler`. `JsonMapper` (`tools.jackson.databind.json.JsonMapper`) is the Jackson 3 mapper that Boot 4 auto-configures; on Boot 3 inject `com.fasterxml.jackson.databind.ObjectMapper` instead.

```java
package com.example.todo.security;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Writes RFC 9457 problem details from security components, which run before Spring MVC
 * (so @RestControllerAdvice cannot handle their errors). Same fields as GlobalExceptionHandler.
 */
@Component
public class ProblemResponseWriter {

    private final JsonMapper jsonMapper;

    public ProblemResponseWriter(JsonMapper jsonMapper) {
        this.jsonMapper = jsonMapper;
    }

    public void write(HttpServletRequest request, HttpServletResponse response, HttpStatus status, String detail)
            throws IOException {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("title", status.getReasonPhrase());
        body.put("status", status.value());
        body.put("detail", detail);
        body.put("instance", request.getRequestURI());

        response.setStatus(status.value());
        response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        jsonMapper.writeValue(response.getOutputStream(), body);
    }
}
```

### RestAuthenticationEntryPoint.java

```java
package com.example.todo.security;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.stereotype.Component;

import java.io.IOException;

/** 401 for unauthenticated requests to protected routes: ProblemDetail body + WWW-Authenticate (RFC 6750). */
@Component
public class RestAuthenticationEntryPoint implements AuthenticationEntryPoint {

    private final ProblemResponseWriter writer;

    public RestAuthenticationEntryPoint(ProblemResponseWriter writer) {
        this.writer = writer;
    }

    @Override
    public void commence(HttpServletRequest request, HttpServletResponse response,
                         AuthenticationException authException) throws IOException {
        boolean invalidToken = request.getAttribute(JwtAuthenticationFilter.INVALID_TOKEN_ATTRIBUTE) != null;
        response.setHeader(HttpHeaders.WWW_AUTHENTICATE,
                invalidToken ? "Bearer error=\"invalid_token\"" : "Bearer");
        writer.write(request, response, HttpStatus.UNAUTHORIZED,
                invalidToken ? "The access token is invalid or expired" : "Authentication is required");
    }
}
```

### RestAccessDeniedHandler.java

```java
package com.example.todo.security;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.stereotype.Component;

import java.io.IOException;

/** 403 for authenticated users who lack permission (e.g. a future role check), as ProblemDetail. */
@Component
public class RestAccessDeniedHandler implements AccessDeniedHandler {

    private final ProblemResponseWriter writer;

    public RestAccessDeniedHandler(ProblemResponseWriter writer) {
        this.writer = writer;
    }

    @Override
    public void handle(HttpServletRequest request, HttpServletResponse response,
                       AccessDeniedException accessDeniedException) throws IOException {
        writer.write(request, response, HttpStatus.FORBIDDEN, "You do not have permission to access this resource");
    }
}
```

### SecurityConfig.java

Lambda DSL only: Spring Security 7 removed `and()` and the non-lambda configurers. The `UserDetailsService` bean is required for a clean log. Without it, Boot 4.2 auto-configures an in-memory user and prints `Using generated security password: ...` at startup (verified).

```java
package com.example.todo.security;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

import java.time.Clock;

@Configuration
@EnableWebSecurity
@EnableConfigurationProperties(JwtProperties.class)
public class SecurityConfig {

    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http,
                                            JwtService jwtService,
                                            RestAuthenticationEntryPoint authenticationEntryPoint,
                                            RestAccessDeniedHandler accessDeniedHandler) throws Exception {
        http
                // No cookies or server sessions are used, so there is nothing for CSRF to abuse.
                .csrf(AbstractHttpConfigurer::disable)
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .httpBasic(AbstractHttpConfigurer::disable)
                .formLogin(AbstractHttpConfigurer::disable)
                .logout(AbstractHttpConfigurer::disable)
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers("/api/public/**", "/api/auth/**").permitAll()
                        .requestMatchers("/error").permitAll()
                        .anyRequest().authenticated())
                .exceptionHandling(exceptions -> exceptions
                        .authenticationEntryPoint(authenticationEntryPoint)
                        .accessDeniedHandler(accessDeniedHandler))
                .addFilterBefore(new JwtAuthenticationFilter(jwtService), UsernamePasswordAuthenticationFilter.class);
        return http.build();
    }

    @Bean
    PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder(10);
    }

    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }

    /**
     * Login is handled by AuthService, not by Spring Security's form/basic login. Declaring this bean
     * stops Boot from creating a default in-memory user with a generated password.
     */
    @Bean
    UserDetailsService userDetailsService() {
        return username -> {
            throw new UsernameNotFoundException("Not used: authentication is token based");
        };
    }
}
```

## Changes to existing classes

### dto/AuthResponse.java (new; delete `dto/LoginResponse.java`)

```java
package com.example.todo.dto;

/** Returned by register and login. The token is shown once, here, and never logged. */
public record AuthResponse(String token, String tokenType, long expiresIn, UserResponse user) {

    public static AuthResponse bearer(String token, long expiresInSeconds, UserResponse user) {
        return new AuthResponse(token, "Bearer", expiresInSeconds, user);
    }
}
```

### entity/AppUser.java (comment on the password field only)

```java
    /** BCrypt hash (60 characters, starts with "$2a$"); never the raw password. */
    @Column(nullable = false, length = 100)
    private String password;
```

The column is already 100 characters wide; a BCrypt hash needs 60.

### service/AuthService.java

```java
package com.example.todo.service;

import com.example.todo.dto.AuthResponse;
import com.example.todo.dto.LoginRequest;
import com.example.todo.dto.RegisterRequest;
import com.example.todo.dto.UserResponse;
import com.example.todo.entity.AppUser;
import com.example.todo.exception.ConflictException;
import com.example.todo.exception.InvalidCredentialsException;
import com.example.todo.repository.AppUserRepository;
import com.example.todo.security.JwtService;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;

@Service
@RequiredArgsConstructor
public class AuthService {

    private final AppUserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;

    /** Hash compared against when the user does not exist, so both failure paths cost one BCrypt check. */
    private String dummyHash;

    @Transactional
    public AuthResponse register(RegisterRequest request) {
        String username = request.username().trim();
        if (userRepository.existsByUsername(username)) {
            throw new ConflictException("Username '" + username + "' is already taken");
        }
        try {
            AppUser saved = userRepository.saveAndFlush(
                    new AppUser(username, passwordEncoder.encode(request.password())));
            return tokenFor(saved);
        } catch (DataIntegrityViolationException e) {
            throw new ConflictException("Username '" + username + "' is already taken");
        }
    }

    @Transactional(readOnly = true)
    public AuthResponse login(LoginRequest request) {
        Optional<AppUser> user = userRepository.findByUsername(request.username().trim());
        String hash = user.map(AppUser::getPassword).orElseGet(this::dummyHash);
        boolean matches = passwordEncoder.matches(request.password(), hash);
        if (user.isEmpty() || !matches) {
            // Same exception and message for "unknown user" and "wrong password".
            throw new InvalidCredentialsException();
        }
        return tokenFor(user.get());
    }

    private AuthResponse tokenFor(AppUser user) {
        JwtService.IssuedToken issued = jwtService.issue(user.getId(), user.getUsername());
        return AuthResponse.bearer(issued.token(), issued.expiresInSeconds(), UserResponse.from(user));
    }

    private String dummyHash() {
        if (dummyHash == null) {
            dummyHash = passwordEncoder.encode("dummy-password-for-timing");
        }
        return dummyHash;
    }
}
```

### controller/AuthController.java

```java
package com.example.todo.controller;

import com.example.todo.dto.AuthResponse;
import com.example.todo.dto.LoginRequest;
import com.example.todo.dto.RegisterRequest;
import com.example.todo.service.AuthService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
public class AuthController {

    private final AuthService authService;

    @PostMapping("/register")
    @ResponseStatus(HttpStatus.CREATED)
    public AuthResponse register(@Valid @RequestBody RegisterRequest request) {
        return authService.register(request);
    }

    @PostMapping("/login")
    public AuthResponse login(@Valid @RequestBody LoginRequest request) {
        return authService.login(request);
    }
}
```

### controller/TodoController.java

The `X-User-Id` header and the `USER_HEADER` constant are gone. `TodoService` is unchanged: it still scopes every query by owner id, which now comes from the verified token.

```java
package com.example.todo.controller;

import com.example.todo.dto.TodoRequest;
import com.example.todo.dto.TodoResponse;
import com.example.todo.security.AuthenticatedUser;
import com.example.todo.service.TodoService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** The current user comes only from the verified JWT (the authenticated principal). */
@RestController
@RequestMapping("/api/todos")
@RequiredArgsConstructor
public class TodoController {

    private final TodoService todoService;

    @GetMapping
    public List<TodoResponse> list(@AuthenticationPrincipal AuthenticatedUser user) {
        return todoService.list(user.id());
    }

    @GetMapping("/{id}")
    public TodoResponse get(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable Long id) {
        return todoService.get(user.id(), id);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public TodoResponse create(@AuthenticationPrincipal AuthenticatedUser user,
                               @Valid @RequestBody TodoRequest request) {
        return todoService.create(user.id(), request);
    }

    @PutMapping("/{id}")
    public TodoResponse update(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable Long id,
                               @Valid @RequestBody TodoRequest request) {
        return todoService.update(user.id(), id, request);
    }

    @PatchMapping("/{id}/toggle")
    public TodoResponse toggle(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable Long id) {
        return todoService.toggle(user.id(), id);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable Long id) {
        todoService.delete(user.id(), id);
    }
}
```

## Frontend

### src/session.ts (complete)

```ts
import { useSyncExternalStore } from 'react'

/**
 * The client-side session: the JWT returned by login plus the user it belongs to.
 * The server trusts only the token's signature, never the userId stored here.
 *
 * Stored in localStorage so it survives reloads. Trade-off: any script running on the page
 * (an XSS bug) can read it. The alternative is an httpOnly cookie, which needs CSRF protection.
 */
export interface Session {
  token: string
  /** Epoch milliseconds after which the token is no longer accepted by the server. */
  expiresAt: number
  userId: number
  username: string
}

const STORAGE_KEY = 'todo-app.session'
const listeners = new Set<() => void>()

let cachedRaw: string | null = null
let cachedSession: Session | null = null

function parse(raw: string | null): Session | null {
  if (!raw) return null
  try {
    const value = JSON.parse(raw) as Partial<Session>
    if (
      typeof value.token === 'string' &&
      typeof value.expiresAt === 'number' &&
      typeof value.userId === 'number' &&
      typeof value.username === 'string'
    ) {
      return { token: value.token, expiresAt: value.expiresAt, userId: value.userId, username: value.username }
    }
  } catch {
    // Corrupt value: treat as logged out.
  }
  return null
}

export function getSession(): Session | null {
  const raw = localStorage.getItem(STORAGE_KEY)
  if (raw !== cachedRaw) {
    cachedRaw = raw
    cachedSession = parse(raw)
  }
  if (cachedSession && cachedSession.expiresAt <= Date.now()) {
    return null // expired tokens are useless; the server would answer 401
  }
  return cachedSession
}

function notify() {
  listeners.forEach((listener) => listener())
}

export function saveSession(session: Session) {
  localStorage.setItem(STORAGE_KEY, JSON.stringify(session))
  notify()
}

export function clearSession() {
  localStorage.removeItem(STORAGE_KEY)
  notify()
}

function subscribe(listener: () => void) {
  listeners.add(listener)
  const onStorage = (event: StorageEvent) => {
    if (event.key === STORAGE_KEY || event.key === null) listener()
  }
  window.addEventListener('storage', onStorage)
  return () => {
    listeners.delete(listener)
    window.removeEventListener('storage', onStorage)
  }
}

/** Current session, re-rendering on login/logout (also across browser tabs). */
export function useSession(): Session | null {
  return useSyncExternalStore(subscribe, getSession)
}
```

### src/api.ts (complete)

```ts
import { clearSession, getSession } from './session'

export interface Todo {
  id: number
  title: string
  description: string | null
  completed: boolean
  dueDate: string | null // YYYY-MM-DD
  createdAt: string
  updatedAt: string
}

export interface TodoInput {
  title: string
  description: string | null
  dueDate: string | null
}

/** Returned by both register and login. */
export interface AuthResult {
  token: string
  tokenType: 'Bearer'
  expiresIn: number // seconds
  user: { id: number; username: string }
}

/** RFC 9457 problem details, as returned by the backend's GlobalExceptionHandler. */
interface ProblemDetail {
  title?: string
  status?: number
  detail?: string
  errors?: Record<string, string>
}

export class ApiError extends Error {
  readonly status: number
  readonly fieldErrors: Record<string, string>

  constructor(status: number, message: string, fieldErrors: Record<string, string> = {}) {
    super(message)
    this.name = 'ApiError'
    this.status = status
    this.fieldErrors = fieldErrors
  }
}

interface RequestOptions {
  method?: string
  body?: unknown
  /** Send the stored JWT as "Authorization: Bearer <token>". */
  withAuth?: boolean
}

async function request<T>(path: string, { method = 'GET', body, withAuth = false }: RequestOptions = {}): Promise<T> {
  const headers: Record<string, string> = { Accept: 'application/json' }
  if (body !== undefined) headers['Content-Type'] = 'application/json'
  if (withAuth) {
    const session = getSession()
    if (!session) {
      clearSession() // also drops an expired session, so the route guard redirects to /login
      throw new ApiError(401, 'Your session has expired. Please sign in again.')
    }
    headers.Authorization = `Bearer ${session.token}`
  }

  let response: Response
  try {
    response = await fetch(`/api${path}`, {
      method,
      headers,
      body: body === undefined ? undefined : JSON.stringify(body),
    })
  } catch {
    throw new ApiError(0, 'Cannot reach the server. Check your connection and try again.')
  }

  if (response.status === 401 && withAuth) {
    // Token rejected (expired, tampered, or signed with a rotated key): log out.
    clearSession()
    throw new ApiError(401, 'Your session has expired. Please sign in again.')
  }
  if (!response.ok) {
    throw await toApiError(response)
  }
  if (response.status === 204) return undefined as T
  return (await response.json()) as T
}

async function toApiError(response: Response): Promise<ApiError> {
  let problem: ProblemDetail = {}
  const contentType = response.headers.get('Content-Type') ?? ''
  if (contentType.includes('json')) {
    try {
      problem = (await response.json()) as ProblemDetail
    } catch {
      // Ignore unparsable bodies; fall back to a generic message below.
    }
  }
  const fallback =
    response.status >= 500 && !problem.detail
      ? 'The server is unavailable. Is the backend running on port 8080?'
      : `Request failed (${response.status})`
  return new ApiError(response.status, problem.detail ?? problem.title ?? fallback, problem.errors ?? {})
}

export const authApi = {
  register: (username: string, password: string) =>
    request<AuthResult>('/auth/register', { method: 'POST', body: { username, password } }),
  login: (username: string, password: string) =>
    request<AuthResult>('/auth/login', { method: 'POST', body: { username, password } }),
}

export const todoApi = {
  list: () => request<Todo[]>('/todos', { withAuth: true }),
  create: (input: TodoInput) => request<Todo>('/todos', { method: 'POST', body: input, withAuth: true }),
  update: (id: number, input: TodoInput) =>
    request<Todo>(`/todos/${id}`, { method: 'PUT', body: input, withAuth: true }),
  toggle: (id: number) => request<Todo>(`/todos/${id}/toggle`, { method: 'PATCH', withAuth: true }),
  remove: (id: number) => request<void>(`/todos/${id}`, { method: 'DELETE', withAuth: true }),
}

export function errorMessage(error: unknown): string {
  return error instanceof Error ? error.message : 'Something went wrong.'
}
```

### src/pages/LoginPage.tsx (inside `handleSubmit`)

```tsx
      const result = await authApi.login(username.trim(), password)
      saveSession({
        token: result.token,
        expiresAt: Date.now() + result.expiresIn * 1000,
        userId: result.user.id,
        username: result.user.username,
      })
      navigate('/todos', { replace: true })
```

### src/pages/RegisterPage.tsx (inside `handleSubmit`)

```tsx
      const result = await authApi.register(username.trim(), password)
      navigate('/login', { replace: true, state: { registered: result.user.username } })
```

Registration also returns a token; this app still sends the user to the login page, which keeps the change small. Signing in directly after registering is equally valid.

### src/components/ProtectedRoute.tsx (comment only)

```tsx
/**
 * Client-side guard for UX only: it hides the page when there is no unexpired token.
 * The real protection is the server rejecting requests without a valid JWT.
 */
```

`TodosPage` needs no change: it reads `session.username`, which the new `Session` still has.

## Tests

### ApiTestSupport.java (shared base class)

```java
package com.example.todo.controller;

import com.jayway.jsonpath.JsonPath;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Shared setup and helpers for the MockMvc integration tests (in-memory H2, "test" profile). */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
public abstract class ApiTestSupport {

    protected static final String PASSWORD = "secret123";

    @Autowired
    protected MockMvc mvc;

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

    /** Creates a todo as the given user and returns its id. */
    protected long createTodo(TestUser user, String title) throws Exception {
        String body = mvc.perform(post("/api/todos")
                        .header(HttpHeaders.AUTHORIZATION, user.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"title": "%s", "description": "desc", "dueDate": "2030-01-15"}""".formatted(title)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return ((Number) JsonPath.read(body, "$.id")).longValue();
    }
}
```

### AuthControllerTest.java

```java
package com.example.todo.controller;

import com.example.todo.repository.AppUserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.matchesPattern;
import static org.hamcrest.Matchers.notNullValue;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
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

        String stored = userRepository.findByUsername(username).orElseThrow().getPassword();
        assertThat(stored).isNotEqualTo(PASSWORD).startsWith("$2a$10$").hasSize(60);
        assertThat(passwordEncoder.matches(PASSWORD, stored)).isTrue();
    }

    @Test
    void registerWithTakenUsernameReturns409() throws Exception {
        String username = uniqueUsername("bob");
        postJson("/api/auth/register", json(username, PASSWORD)).andExpect(status().isCreated());

        postJson("/api/auth/register", json(username, "other123"))
                .andExpect(status().isConflict())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(409));
    }

    @Test
    void registerWithInvalidDataReturns400WithFieldErrors() throws Exception {
        postJson("/api/auth/register", json("ab", ""))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.errors.username").exists())
                .andExpect(jsonPath("$.errors.password").exists());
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
                .andExpect(jsonPath("$.errors.username").exists());
    }
}
```

### TodoControllerTest.java

The baseline's `missingUserHeaderReturns400` test is removed: a request without a token now gets 401, covered by `JwtSecurityTest`.

```java
package com.example.todo.controller;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;

import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class TodoControllerTest extends ApiTestSupport {

    private static final String AUTH = HttpHeaders.AUTHORIZATION;

    @Test
    void createAndReadTodo() throws Exception {
        TestUser user = registerUser("crud");

        mvc.perform(post("/api/todos").header(AUTH, user.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"title": "Buy milk", "description": "2 litres", "dueDate": "2030-05-01"}"""))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.title").value("Buy milk"))
                .andExpect(jsonPath("$.description").value("2 litres"))
                .andExpect(jsonPath("$.dueDate").value("2030-05-01"))
                .andExpect(jsonPath("$.completed").value(false))
                .andExpect(jsonPath("$.createdAt").exists())
                .andExpect(jsonPath("$.owner").doesNotExist());

        mvc.perform(get("/api/todos").header(AUTH, user.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].title").value("Buy milk"));
    }

    @Test
    void getUpdateToggleAndDeleteTodo() throws Exception {
        TestUser user = registerUser("crud");
        long todo = createTodo(user, "Original");

        mvc.perform(get("/api/todos/{id}", todo).header(AUTH, user.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("Original"));

        mvc.perform(put("/api/todos/{id}", todo).header(AUTH, user.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"title": "Updated", "description": null, "dueDate": null}"""))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("Updated"))
                .andExpect(jsonPath("$.description").isEmpty())
                .andExpect(jsonPath("$.dueDate").isEmpty())
                .andExpect(jsonPath("$.completed").value(false));

        mvc.perform(patch("/api/todos/{id}/toggle", todo).header(AUTH, user.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.completed").value(true));
        mvc.perform(patch("/api/todos/{id}/toggle", todo).header(AUTH, user.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.completed").value(false));

        mvc.perform(delete("/api/todos/{id}", todo).header(AUTH, user.bearer()))
                .andExpect(status().isNoContent());
        mvc.perform(get("/api/todos/{id}", todo).header(AUTH, user.bearer()))
                .andExpect(status().isNotFound());
    }

    @Test
    void userCannotSeeOrModifyAnotherUsersTodo() throws Exception {
        TestUser alice = registerUser("alice");
        TestUser bob = registerUser("bob");
        long bobsTodo = createTodo(bob, "Bob's secret");

        mvc.perform(get("/api/todos/{id}", bobsTodo).header(AUTH, alice.bearer()))
                .andExpect(status().isNotFound())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));
        mvc.perform(put("/api/todos/{id}", bobsTodo).header(AUTH, alice.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\": \"hacked\"}"))
                .andExpect(status().isNotFound());
        mvc.perform(patch("/api/todos/{id}/toggle", bobsTodo).header(AUTH, alice.bearer()))
                .andExpect(status().isNotFound());
        mvc.perform(delete("/api/todos/{id}", bobsTodo).header(AUTH, alice.bearer()))
                .andExpect(status().isNotFound());
        mvc.perform(get("/api/todos").header(AUTH, alice.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(0)));

        mvc.perform(get("/api/todos/{id}", bobsTodo).header(AUTH, bob.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("Bob's secret"));
    }

    @Test
    void createWithInvalidDataReturns400WithFieldErrors() throws Exception {
        TestUser user = registerUser("val");

        mvc.perform(post("/api/todos").header(AUTH, user.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\": \"   \"}"))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.errors.title").exists());

        mvc.perform(post("/api/todos").header(AUTH, user.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\": \"%s\", \"description\": \"%s\"}"
                                .formatted("x".repeat(101), "y".repeat(501))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.title").exists())
                .andExpect(jsonPath("$.errors.description").exists());
    }

    @Test
    void unknownTodoReturns404() throws Exception {
        TestUser user = registerUser("nf");
        mvc.perform(get("/api/todos/{id}", 999_999).header(AUTH, user.bearer()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404));
    }
}
```

### JwtSecurityTest.java (integration, real filter chain)

`impersonationByForgedUserIdHeaderIsImpossible` replaces the baseline's `KnownVulnerabilitiesTest.anyoneCanImpersonateAnotherUserByChangingHeader`; delete that class.

```java
package com.example.todo.security;

import com.example.todo.controller.ApiTestSupport;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** End-to-end checks of the JWT protection through the real filter chain. */
class JwtSecurityTest extends ApiTestSupport {

    private static final String AUTH = HttpHeaders.AUTHORIZATION;

    @Autowired
    JwtProperties jwtProperties;

    @Test
    void noTokenReturns401ProblemWithWwwAuthenticate() throws Exception {
        mvc.perform(get("/api/todos"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, "Bearer"))
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.title").value("Unauthorized"))
                .andExpect(jsonPath("$.instance").value("/api/todos"));
    }

    @Test
    void malformedTokenReturns401() throws Exception {
        mvc.perform(get("/api/todos").header(AUTH, "Bearer not-a-jwt"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, "Bearer error=\"invalid_token\""));
    }

    @Test
    void tamperedSignatureReturns401() throws Exception {
        TestUser user = registerUser("tamper");
        String token = user.token();
        char last = token.charAt(token.length() - 1);
        String tampered = token.substring(0, token.length() - 1) + (last == 'A' ? 'B' : 'A');

        mvc.perform(get("/api/todos").header(AUTH, "Bearer " + tampered))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void tokenSignedWithAnotherKeyReturns401() throws Exception {
        TestUser user = registerUser("otherkey");
        JwtProperties otherKey = new JwtProperties(
                "b3RoZXItc2VjcmV0LW9mLWF0LWxlYXN0LTMyLWJ5dGVzLWxvbmctMTIzNDU2Nzg=", Duration.ofMinutes(60));
        String forged = new JwtService(otherKey, Clock.systemUTC()).issue(user.id(), user.username()).token();

        mvc.perform(get("/api/todos").header(AUTH, "Bearer " + forged))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void expiredTokenReturns401() throws Exception {
        TestUser user = registerUser("expired");
        // Same key, but issued two hours ago with a 60-minute lifetime. No sleeping needed.
        Clock twoHoursAgo = Clock.fixed(Instant.now().minus(Duration.ofHours(2)), ZoneOffset.UTC);
        String expired = new JwtService(jwtProperties, twoHoursAgo).issue(user.id(), user.username()).token();

        mvc.perform(get("/api/todos").header(AUTH, "Bearer " + expired))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, "Bearer error=\"invalid_token\""));
    }

    @Test
    void validTokenReturns200() throws Exception {
        TestUser user = registerUser("valid");
        mvc.perform(get("/api/todos").header(AUTH, user.bearer()))
                .andExpect(status().isOk());
    }

    @Test
    void publicEndpointsWorkWithoutTokenAndIgnoreBadTokens() throws Exception {
        mvc.perform(get("/api/public/ping"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ok"));
        mvc.perform(get("/api/public/ping").header(AUTH, "Bearer garbage"))
                .andExpect(status().isOk());
    }

    @Test
    void impersonationByForgedUserIdHeaderIsImpossible() throws Exception {
        // Replaces the baseline's anyoneCanImpersonateAnotherUserByChangingHeader test.
        TestUser alice = registerUser("alice");
        TestUser bob = registerUser("bob");
        long bobsTodo = createTodo(bob, "Bob's private todo");
        createTodo(alice, "Alice's todo");

        // The old attack: send Bob's id in X-User-Id. Without a token it is simply 401...
        mvc.perform(get("/api/todos").header("X-User-Id", bob.id()))
                .andExpect(status().isUnauthorized());

        // ...and with Alice's token the header is ignored: she still sees only her own data.
        mvc.perform(get("/api/todos").header(AUTH, alice.bearer()).header("X-User-Id", bob.id()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].title").value("Alice's todo"));
        mvc.perform(get("/api/todos/{id}", bobsTodo).header(AUTH, alice.bearer()).header("X-User-Id", bob.id()))
                .andExpect(status().isNotFound());
    }
}
```

### JwtServiceTest.java (unit, no Spring context)

```java
package com.example.todo.security;

import io.jsonwebtoken.ExpiredJwtException;
import io.jsonwebtoken.JwtException;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Base64;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Unit tests: no Spring context, time controlled by a mutable Clock. */
class JwtServiceTest {

    private static final String SECRET = Base64.getEncoder()
            .encodeToString("unit-test-secret-that-is-at-least-32-bytes!".getBytes(StandardCharsets.UTF_8));
    private static final JwtProperties PROPERTIES = new JwtProperties(SECRET, Duration.ofMinutes(60));

    /** A clock whose time the test can move forward. */
    static final class MutableClock extends Clock {
        private Instant now;

        MutableClock(Instant start) {
            this.now = start;
        }

        void advance(Duration duration) {
            now = now.plus(duration);
        }

        @Override
        public java.time.ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(java.time.ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }

    @Test
    void issuedTokenVerifiesToTheSameUser() {
        JwtService service = new JwtService(PROPERTIES, Clock.systemUTC());
        JwtService.IssuedToken issued = service.issue(42L, "alice");

        assertThat(issued.expiresInSeconds()).isEqualTo(3600);
        assertThat(service.verify(issued.token())).isEqualTo(new AuthenticatedUser(42L, "alice"));
    }

    @Test
    void tokenExpiresAfterConfiguredLifetime() {
        MutableClock clock = new MutableClock(Instant.parse("2026-01-01T10:00:00Z"));
        JwtService service = new JwtService(PROPERTIES, clock);
        String token = service.issue(1L, "bob").token();

        clock.advance(Duration.ofMinutes(59));
        assertThat(service.verify(token).id()).isEqualTo(1L);

        clock.advance(Duration.ofMinutes(2));
        assertThatThrownBy(() -> service.verify(token)).isInstanceOf(ExpiredJwtException.class);
    }

    @Test
    void unsignedTokenIsRejected() {
        JwtService service = new JwtService(PROPERTIES, Clock.systemUTC());
        Base64.Encoder b64 = Base64.getUrlEncoder().withoutPadding();
        String header = b64.encodeToString("{\"alg\":\"none\"}".getBytes(StandardCharsets.UTF_8));
        String payload = b64.encodeToString("{\"sub\":\"1\",\"exp\":4102444800}".getBytes(StandardCharsets.UTF_8));

        assertThatThrownBy(() -> service.verify(header + "." + payload + "."))
                .isInstanceOf(JwtException.class);
    }

    @Test
    void shortSecretFailsFast() {
        String shortSecret = Base64.getEncoder().encodeToString("too-short".getBytes(StandardCharsets.UTF_8));
        assertThatThrownBy(() -> new JwtProperties(shortSecret, Duration.ofMinutes(60)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("at least 32 bytes");
    }

    @Test
    void missingSecretFailsFast() {
        assertThatThrownBy(() -> new JwtProperties(" ", Duration.ofMinutes(60)))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
```

Result in the verification tree: `TodoApiApplicationTests` 1, `AuthControllerTest` 7, `PublicControllerTest` 1, `TodoControllerTest` 5, `JwtSecurityTest` 8, `JwtServiceTest` 5; 27 tests, 0 failures.

## What to verify first if the build fails

1. **jjwt API names** (0.12+): `Jwts.parser()` (not `parserBuilder()`), `verifyWith(SecretKey)` (not `setSigningKey`), `parseSignedClaims` (not `parseClaimsJws`), `getPayload()` (not `getBody()`), builder methods `subject` / `issuedAt` / `expiration` (not `setSubject` etc.), `Jwts.SIG.HS256` (not `SignatureAlgorithm.HS256`). Older tutorials use the removed names.
2. **`JsonMapper` not found**: you are on Boot 3 (Jackson 2). Inject `com.fasterxml.jackson.databind.ObjectMapper` in `ProblemResponseWriter`.
3. **`AutoConfigureMockMvc` not found**: Boot 4 moved it to `org.springframework.boot.webmvc.test.autoconfigure` and needs `spring-boot-starter-webmvc-test`.
4. **`WeakKeyException` at startup**: the decoded secret is shorter than 32 bytes. `JwtProperties` should catch it first with a clearer message.
5. **Every request returns 401, even with a token**: check that the header is exactly `Authorization: Bearer <token>`, that the filter is added with `addFilterBefore(..., UsernamePasswordAuthenticationFilter.class)`, and that the secret used to sign equals the one used to verify.
6. **Public routes return 401**: the `permitAll()` matchers must come before `anyRequest().authenticated()`, and `/error` must be permitted, or a 400 or 404 on a public route turns into a 401.
7. **The filter runs twice** or for every request: it must not be a `@Component`. It is created with `new` inside `SecurityConfig`.
