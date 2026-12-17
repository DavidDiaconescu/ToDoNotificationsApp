---
name: jwt-auth-spring-boot
description: Explain, design, and implement stateless JWT authentication in a Java / Maven / Spring Boot (Spring MVC) REST API using Spring Security, jjwt (HS256), a OncePerRequestFilter that turns "Authorization: Bearer <token>" into the authenticated principal, BCrypt password hashing, and RFC 9457 ProblemDetail 401/403 responses with WWW-Authenticate, plus the matching frontend changes (store the token, send the Bearer header, log out on 401). Use this skill whenever the user wants to add, implement, set up, or fix authentication, login, registration, JWT, bearer or access tokens, or 401/403 handling; wants to protect or secure endpoints or "lock down the API"; reports that "users can see each other's data", "anyone can call my API", or that identity comes from a client-supplied header such as X-User-Id; asks about password hashing or plain-text passwords; or wants JWT explained or compared with sessions, cookies, or OAuth2 in a Spring Boot project, even if they never say "JWT".
compatibility: Java 17+, Maven 3.9+, Spring Boot 4.2.x (Spring MVC), Spring Security 7.2.x, jjwt 0.13.0 (io.jsonwebtoken, latest on Maven Central, verified 2026-12-16). Notes for adapting to Boot 3.x / Spring Security 6.x are included. Not for WebFlux.
---

# JWT authentication in a Spring Boot REST API (Java 17, Maven)

Three modes: **Learn**, **Propose**, **Implement**. Choose the mode first (Step 0), then follow that mode's section. Detail lives in `references/`; read a file when the section says so.

- `references/jwt-concepts.md`: how a JWT works (header, payload, signature), HS256 vs RS256, standard claims, stateless vs sessions, client-side storage, revocation, a decoded example. Read for Learn mode and for any "why" question.
- `references/spring-boot-implementation.md`: complete, compiled and tested code for every class, the configuration, the frontend changes and the tests. Read before writing any code in Implement mode.
- `references/skeleton-app.md`: the baseline todo app (pinned versions, endpoints, intentional gaps) this skill is designed to be applied to. Read first in Implement mode when working in this repository.

## Design at a glance

| Concern | Decision | Why |
|---|---|---|
| Token | Signed JWT, HS256, built and verified with jjwt 0.13 | One shared secret, no key infrastructure; jjwt rejects unsigned tokens when `verifyWith` is used |
| Issuing | `POST /api/auth/login` and `POST /api/auth/register` return the token | The client is signed in right after either call |
| Validation | `JwtAuthenticationFilter extends OncePerRequestFilter`, added before `UsernamePasswordAuthenticationFilter` | Runs once per request, before authorization decisions |
| Session model | Stateless `SecurityFilterChain`: `SessionCreationPolicy.STATELESS`, CSRF disabled, no form or basic login | No cookies and no server session, so there is no CSRF surface and any instance can serve any request |
| Identity | The `sub` claim (user id) becomes an `AuthenticatedUser` principal, read with `@AuthenticationPrincipal` | Identity comes only from a verified signature, **never** from a client header or body field |
| Passwords | `BCryptPasswordEncoder(10)` as the `PasswordEncoder` bean; hash on register, `matches` on login | Slow salted hash; a database leak does not reveal passwords |
| Secret | `app.jwt.secret` from env var `JWT_SECRET`: base64, at least 32 bytes (256 bits); validated at startup | HS256 needs a 256-bit key; fail fast instead of failing on the first request |
| Expiry | `app.jwt.expiration`, default `60m`; checked against an injectable `Clock` | Limits the damage of a stolen token; testable without sleeping |
| 401 | `AuthenticationEntryPoint` writes RFC 9457 ProblemDetail + `WWW-Authenticate: Bearer` (`error="invalid_token"` when a token was sent) | Standard (RFC 6750) and the same format as the app's other errors |
| 403 | `AccessDeniedHandler`, same ProblemDetail format | Authenticated but not allowed (roles, later) |
| Frontend | Store `{token, expiresAt, user}`, send `Authorization: Bearer`, clear the session and go to login on 401 | The browser stops inventing identity |

Versions verified in `references/spring-boot-implementation.md`: Java 17, Spring Boot **4.2.0**, Spring Security **7.2.0**, jjwt **0.13.0**. If the project uses other versions, keep them and adapt (see "Adapting to other Boot versions").

## Precision rules (apply in every mode)

1. **State exact values, never "a secure setup".** Algorithm (HS256), expiry (60 minutes), secret length (at least 32 bytes after base64 decoding), BCrypt strength (10), and the route list: public `/api/public/**`, `/api/auth/**`, `/error`; everything else authenticated.
2. **Separate facts from assumptions.** What you read in `pom.xml`, the code or the user's message is a fact. Expiry, number of instances, frontend origin, existing user data: assumptions unless stated. Label them.
3. **Verify library APIs against the installed versions**, not memory. Spring Security 7 (Boot 4) accepts the lambda DSL only (`and()` is gone). jjwt 0.12+ renamed most methods (`parseSignedClaims`, `verifyWith`, `getPayload`). Boot 4 moved test packages and split starters. When a name does not resolve, check the jar or javadoc of the pinned version.
4. **Never claim "secured" or "protected" without a test** showing 401 without a token **and** 200 with a valid one, on the same endpoint. Before the test runs, write "should return 401".
5. **Never log, print or return tokens or passwords**, including in exception messages, test output and your report. Show at most the first 20 characters of a token.
6. **List the design's limitations** that apply (no server-side revocation, token readable by XSS when stored in `localStorage`, shared secret across instances). See "Rules and pitfalls".

## Step 0: Choose the mode

| Signal in the request | Mode | May edit files? |
|---|---|---|
| "what is", "explain", "how does", "difference between", "JWT vs sessions" | Learn | No |
| "how should I", "which option", "is JWT right for", "ideas", "review my auth" | Propose | No |
| Explicit instruction to add / implement / apply / set up / fix authentication, login, JWT or endpoint protection | Implement | Yes |

- If the request is ambiguous, do **not** change code. Answer in Propose mode and end by asking whether to implement.
- When the user moves from Propose to Implement, reuse every decision already made.
- Never modify project files in Learn or Propose mode.

## Mode 1: Learn

Scale to the question; a narrow question gets a narrow answer. Read `references/jwt-concepts.md` and cover, in order:

1. **Authentication vs authorization.** Who you are (401 when unknown) vs what you may do (403 when not allowed).
2. **What a JWT is.** Three base64url parts: header (`alg`), payload (claims `sub`, `iat`, `exp`), signature. The payload is **readable by anyone**: signed, not encrypted.
3. **Why the signature matters.** Only the holder of the secret can produce a valid signature, so the server can trust `sub` without a database lookup. Changing one character of the payload invalidates it.
4. **Stateless vs sessions.** Tokens carry the identity; sessions keep it on the server behind a cookie. Trade-off: easy horizontal scaling vs easy revocation.
5. **The Spring Security vocabulary.** `SecurityFilterChain` (ordered filters and URL rules), `Authentication` (who is calling, with authorities), `SecurityContextHolder` (per-request storage of that `Authentication`), `PasswordEncoder` (hashing), `AuthenticationEntryPoint` (what a 401 looks like).
6. **Two or three relevant pitfalls** from the list below.
7. **One worked example**, end to end:
   1. `POST /api/auth/login {"username":"alice","password":"alice123"}`. `AuthService` loads alice, `passwordEncoder.matches(raw, hash)` is true, `JwtService.issue(1, "alice")` signs `{"sub":"1","username":"alice","iat":1797437768,"exp":1797441368}` with HS256. The response is `{"token":"eyJhbGciOiJIUzI1NiJ9...","tokenType":"Bearer","expiresIn":3600,"user":{"id":1,"username":"alice"}}`.
   2. The client sends `GET /api/todos` with `Authorization: Bearer eyJ...`.
   3. `JwtAuthenticationFilter` verifies signature and `exp`, builds `AuthenticatedUser(1, "alice")`, and stores an authenticated `UsernamePasswordAuthenticationToken` in the `SecurityContextHolder`.
   4. The `authorizeHttpRequests` rule `anyRequest().authenticated()` passes.
   5. `TodoController.list(@AuthenticationPrincipal AuthenticatedUser user)` calls `todoService.list(user.id())`. Alice gets only her todos, whatever headers she adds.
   6. Without the header, step 3 leaves the context empty, step 4 fails, and the `AuthenticationEntryPoint` answers 401.

End with at most one follow-up question or offer.

## Mode 2: Propose

1. **Gather facts.** Inspect the project first when it is accessible; ask only what cannot be found:
   - Spring Boot and Spring Security versions (`pom.xml`, the parent version)
   - Spring MVC or WebFlux (this skill covers MVC only; for WebFlux, say so and point to `SecurityWebFilterChain` and `ReactiveJwtDecoder`)
   - The current identity mechanism: none, a client header such as `X-User-Id`, HTTP Basic, sessions
   - How passwords are stored today (plain text, hash, none)
   - Frontend type: SPA on the same origin (proxy), SPA on another origin (CORS), server-rendered pages, mobile app
   - One instance or several behind a load balancer
   - The existing error format (ProblemDetail or custom)
2. **Present two or three options** from the table, each with pros, cons and exact values.
3. **Recommend one**, with reasoning tied to the gathered facts.
4. **List assumptions** and ask whether to implement.

### Options to choose from

| Option | Fits when | Pros | Cons |
|---|---|---|---|
| A. jjwt + custom `OncePerRequestFilter` (this skill's default) | REST API + SPA or mobile client, learning project, full control wanted | Every step visible; small; no extra infrastructure | You own the filter code; the library is not managed by the Boot BOM |
| B. Spring Security OAuth2 Resource Server (`oauth2ResourceServer(o -> o.jwt(...))`) with `NimbusJwtDecoder.withSecretKey(...)` and `NimbusJwtEncoder` (HS256) | Same as A, prefer framework code over custom code | No custom filter; standard 401 and `WWW-Authenticate` handling; easy later switch to RS256 or an IdP | More configuration concepts (decoder, encoder, JWK source, authorities converter) |
| C. Server-side sessions with cookies (`JSESSIONID`) + CSRF protection | Server-rendered pages, or SPA on the same site; instant logout required | Revocation is trivial; cookie can be `HttpOnly` | Needs CSRF tokens; sticky sessions or a shared store (Spring Session) with several instances |
| D. External identity provider (Keycloak, Auth0, Google) via OAuth2 / OIDC | Real users, SSO, MFA, social login, compliance | No password handling in your app; mature security features | Extra service to run or pay for; more moving parts; overkill for a demo |

### Starting-point values

Use only when the user gave no values; present them as **assumptions** to adjust.

| Setting | Value | Note |
|---|---|---|
| Algorithm | HS256 | RS256 when other services must verify tokens without being able to issue them |
| Expiry | 60 minutes | Shorter (5 to 15 min) with refresh tokens in production |
| Secret | 48 random bytes, base64 (`openssl rand -base64 48`) | Minimum 32 bytes; from `JWT_SECRET`, never committed |
| BCrypt strength | 10 | About 2^10 rounds; raise if login latency allows |
| Public routes | `/api/public/**`, `/api/auth/**`, `/error` | Everything else requires a token |

## Mode 3: Implement

Follow in order. Do not skip steps. The code for every step is in `references/spring-boot-implementation.md`.

### 1. Inspect the project

Read `pom.xml` and note the Java version, the Boot version (parent), the web starter (`spring-boot-starter-webmvc` on Boot 4, `spring-boot-starter-web` on Boot 3) and whether Spring Security is already present. **If WebFlux is on the classpath instead of MVC, stop and tell the user this skill does not apply as written.** Also find the user entity and how passwords are stored, every place identity is taken from the request (`@RequestHeader`, request body fields, query parameters), the `@RestControllerAdvice` and its error format, `application.properties` or `.yml`, the test setup, and the frontend's API helper.

### 2. Fix the parameters

Public routes: `/api/public/**`, `/api/auth/**`, `/error`. Protected: everything else (in practice, everything under `/api/**`). HS256, 60-minute expiry, BCrypt 10. State each assumed value in one line before editing; ask only if the routes are unclear.

### 3. Add the dependencies

`spring-boot-starter-security`; `io.jsonwebtoken:jjwt-api` (compile), `jjwt-impl` and `jjwt-jackson` (runtime), all `0.13.0` via a `jjwt.version` property; test scope `spring-boot-starter-security-test` (Boot 4) or `spring-security-test` (Boot 3).

### 4. Configure

```properties
app.jwt.secret=${JWT_SECRET:<dev-only base64 default>}
app.jwt.expiration=${JWT_EXPIRATION:60m}
```

Bind with a `@ConfigurationProperties(prefix = "app.jwt") record JwtProperties(String secret, Duration expiration)` whose compact constructor rejects a blank, non-base64 or shorter-than-32-byte secret and a non-positive expiry. `JwtService` logs a warning when the dev default is in use. Give the test profile its own secret.

### 5. Add the classes

Copy them from `references/spring-boot-implementation.md` into a `security` subpackage, adjusting the package. One responsibility per class:

| Class | Responsibility |
|---|---|
| `JwtProperties` | Binds and validates `app.jwt.*` at startup |
| `JwtService` | Issues tokens (`sub`, `username`, `iat`, `exp`, HS256) and verifies them with the injected `Clock` |
| `AuthenticatedUser` | The principal record `(Long id, String username)` |
| `JwtAuthenticationFilter` | Bearer header -> verified principal in the `SecurityContext`; marks invalid tokens; skips public routes |
| `SecurityConfig` | `SecurityFilterChain`, `PasswordEncoder`, `Clock`, placeholder `UserDetailsService` |
| `RestAuthenticationEntryPoint` | 401 + `WWW-Authenticate` + ProblemDetail |
| `RestAccessDeniedHandler` | 403 + ProblemDetail |
| `ProblemResponseWriter` | Writes the ProblemDetail JSON for the two handlers above |

The core of the chain is:

```java
http.csrf(AbstractHttpConfigurer::disable)
    .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
    .authorizeHttpRequests(auth -> auth
        .requestMatchers("/api/public/**", "/api/auth/**").permitAll()
        .requestMatchers("/error").permitAll()
        .anyRequest().authenticated())
    .exceptionHandling(e -> e.authenticationEntryPoint(entryPoint).accessDeniedHandler(deniedHandler))
    .addFilterBefore(new JwtAuthenticationFilter(jwtService), UsernamePasswordAuthenticationFilter.class);
```

and of verification: `Jwts.parser().verifyWith(key).clock(...).build().parseSignedClaims(token).getPayload()`.

### 6. Hash passwords

`passwordEncoder.encode(raw)` on register, `passwordEncoder.matches(raw, hash)` on login. **Existing plain-text passwords stop working.** Say which path applies: for a development database (the skeleton's H2 file `backend/data/`), delete it and re-register users; for real users, run a one-time migration that replaces each plain-text value with `encode(value)`, or use `DelegatingPasswordEncoder` with `{noop}` prefixes during a transition. Never keep both formats silently.

### 7. Replace client-supplied identity

In every controller, replace `@RequestHeader("X-User-Id") Long userId` (or any body or query identity field) with `@AuthenticationPrincipal AuthenticatedUser user` and pass `user.id()` to the service. Remove the header constant, its documentation and its 400 "missing header" test. Search the whole codebase, including the frontend, for the header name and confirm zero hits.

### 8. Login and register responses

Both return `{token, tokenType: "Bearer", expiresIn, user: {id, username}}` (register with 201). Unknown user and wrong password produce the **same** 401 body, and both run one BCrypt check (compare against a dummy hash when the user does not exist).

### 9. Lock down dev tools

The H2 console gives direct database access. Set `spring.h2.console.enabled=false` (the reference does). If the team needs it locally, enable it only in a `dev` profile, permit `/h2-console/**` there, and allow same-origin frames (`headers(h -> h.frameOptions(f -> f.sameOrigin()))`).

### 10. Frontend

Store `{token, expiresAt, userId, username}` after login; treat an expired session as logged out; send `Authorization: Bearer <token>` from the API helper; on any 401 from an authenticated call, clear the session (the route guard redirects to `/login`); stop sending `X-User-Id`. Run `npm run build` and `npm run lint`.

### 11. Add tests

Cover every item, with MockMvc against the real filter chain plus a unit test of `JwtService`:

- [ ] No token -> 401, `application/problem+json`, `WWW-Authenticate: Bearer`
- [ ] Malformed token and tampered signature -> 401 with `error="invalid_token"`
- [ ] Token signed with another key -> 401
- [ ] Expired token -> 401, produced with an injectable `Clock` (never `Thread.sleep`)
- [ ] Valid token -> 200
- [ ] Public endpoints -> 200 without a token, and with a garbage token
- [ ] A forged `X-User-Id` is ignored: user A sending B's id with A's token still sees only A's todos
- [ ] Stored password is not the raw value, starts with `$2a$10$`, and `matches` succeeds
- [ ] Wrong password and unknown user return the identical 401 body
- [ ] The baseline impersonation test is **replaced** by one proving impersonation is impossible

On Boot 4, `@AutoConfigureMockMvc` is in `org.springframework.boot.webmvc.test.autoconfigure`.

### 12. Verify and report

Run `./mvnw -q verify` and `npm run build`; start the app and run the "Try it" commands. Report: files changed; the exact values (algorithm, expiry, routes, BCrypt strength); the real test counts and curl status codes; the password migration decision; and the limitations that apply.

## Response contract

- **401 Unauthorized**: no token, malformed, tampered, wrongly signed or expired token on a protected route. Header `WWW-Authenticate: Bearer`, or `Bearer error="invalid_token"` when a token was sent (RFC 6750). Login failures are also 401 but without `WWW-Authenticate` (they come from the controller, not the filter).
- **403 Forbidden**: authenticated, but not allowed (role checks). Never use 403 for a missing token.
- **Another user's resource**: 404, not 403, so its existence is not revealed (unchanged from the baseline).
- **Body**: RFC 9457 `application/problem+json`: `{"title":"Unauthorized","status":401,"detail":"Authentication is required","instance":"/api/todos"}`. The detail never says *why* a token was rejected beyond "invalid or expired".
- **Login/register body**: `{"token":"<jwt>","tokenType":"Bearer","expiresIn":3600,"user":{"id":1,"username":"alice"}}`. `expiresIn` is in seconds.
- Never echo the token in any other response, header or log line.

## Try it

Start the backend (`./mvnw spring-boot:run`), then:

```bash
API=http://localhost:8080; J='Content-Type: application/json'
curl -s -X POST $API/api/auth/register -H "$J" -d '{"username":"alice","password":"alice123"}'
# 201 {"token":"eyJhbGciOiJIUzI1NiJ9...","tokenType":"Bearer","expiresIn":3600,"user":{"id":1,"username":"alice"}}
curl -s -X POST $API/api/auth/register -H "$J" -d '{"username":"bob","password":"bob12345"}' > /dev/null

TOKEN=$(curl -s -X POST $API/api/auth/login -H "$J" \
        -d '{"username":"alice","password":"alice123"}' | jq -r .token)
echo "$TOKEN" | jq -R 'split(".")[1] | @base64d | fromjson'
# {"sub":"1","username":"alice","iat":...,"exp":...}   (exp - iat = 3600)

curl -s -i $API/api/todos | grep -E '^HTTP|^WWW|^\{'
# HTTP/1.1 401, WWW-Authenticate: Bearer, {"title":"Unauthorized","status":401,"detail":"Authentication is required","instance":"/api/todos"}

curl -s -o /dev/null -w '%{http_code}\n' $API/api/todos -H 'Authorization: Bearer abc.def.ghi'
# 401 (WWW-Authenticate: Bearer error="invalid_token")

curl -s -X POST $API/api/todos -H "$J" -H "Authorization: Bearer $TOKEN" -d '{"title":"Alice todo"}' -o /dev/null -w '%{http_code}\n'
# 201
curl -s $API/api/todos -H "Authorization: Bearer $TOKEN" -H 'X-User-Id: 2' | jq -c '[.[].title]'
# ["Alice todo"]   (the forged header is ignored)
curl -s -o /dev/null -w '%{http_code}\n' $API/api/todos -H 'X-User-Id: 2'
# 401   (the baseline's impersonation no longer works)
curl -s -X POST $API/api/auth/login -H "$J" -d '{"username":"nobody","password":"x"}'
# 401 {"detail":"Invalid username or password",...}   (same body as a wrong password)
```

## Rules and pitfalls

Check each against the design and report the ones that apply.

1. **Hard-coded or short secret.** A secret in Git is public. HS256 needs at least 256 bits; jjwt throws `WeakKeyException` below that. Read it from `JWT_SECRET`, validate at startup, and treat the dev default as a known-compromised value.
2. **No expiry.** A token without `exp` is valid forever. Always set `exp`; jjwt checks it automatically during parsing.
3. **Not verifying the signature.** Decoding the payload is not verification. Use `verifyWith(key)` + `parseSignedClaims`, which rejects `alg: none` and unsigned tokens. Never use `parse()` or `parseUnsecuredClaims` for access tokens.
4. **Trusting identity from the request.** User ids from headers (`X-User-Id`), the body or query parameters are attacker-controlled. Identity comes only from the verified principal; ownership checks stay in the service.
5. **Leaking whether a username exists.** Different messages or timings for "unknown user" and "wrong password" enable account enumeration. One message, one BCrypt check on both paths. Registration's 409 still reveals taken names; accept or rate-limit it.
6. **Tokens in `localStorage`.** Any XSS can read them. The alternative, an `HttpOnly` cookie, is not readable by scripts but brings back CSRF. Choose knowingly, and keep XSS out (React escapes output by default; avoid `dangerouslySetInnerHTML`).
7. **No server-side logout.** A stolen token stays valid until `exp`; logout only deletes the client copy. Mitigate with short expiry; refresh tokens or a deny-list are separate work.
8. **CORS when frontend and API are on different origins.** Configure `http.cors(...)` with an explicit origin list and allow the `Authorization` header. Never `*` with credentials. A same-origin dev proxy (Vite) avoids CORS entirely.
9. **Filter order and public routes.** The filter goes before `UsernamePasswordAuthenticationFilter`; `permitAll()` matchers go before `anyRequest()`; `/error` must be permitted; `shouldNotFilter` keeps stale tokens from breaking login. Do not make the filter a `@Component`, or it is also registered as a servlet filter and runs outside the chain.
10. **Several instances behind a load balancer.** Every instance must use the **same** secret, or tokens fail on the "other" server. Given that, stateless tokens make load balancing trivial: no sticky sessions, no shared session store.

## Adapting to other Boot versions

| Aspect | Boot 4.x / Security 7 (baseline) | Boot 3.x / Security 6 |
|---|---|---|
| Web starter | `spring-boot-starter-webmvc` | `spring-boot-starter-web` |
| Security test dependency | `spring-boot-starter-security-test` | `org.springframework.security:spring-security-test` |
| `@AutoConfigureMockMvc` package | `org.springframework.boot.webmvc.test.autoconfigure` | `org.springframework.boot.test.autoconfigure.web.servlet` |
| Mock beans in tests | `@MockitoBean` | `@MockBean` (deprecated from 3.4) |
| Security DSL | Lambda DSL only; `and()` removed | Lambda DSL recommended; `and()` deprecated since 6.1 |
| JSON mapper in `ProblemResponseWriter` | `tools.jackson.databind.json.JsonMapper` (Jackson 3) | `com.fasterxml.jackson.databind.ObjectMapper` (Jackson 2) |
| H2 console | Separate module `spring-boot-h2console` | Part of `spring-boot-autoconfigure` |
| jjwt classes | Unchanged | Unchanged (jjwt 0.12+ API; Java 8+) |

## Short notes (mention, do not over-implement)

- **Refresh tokens**: a long-lived, revocable token stored server-side and exchanged for short access tokens. Separate work: rotation, storage, theft detection.
- **Roles and authorities**: add a `roles` claim, map it to `SimpleGrantedAuthority` in the filter, then use `hasRole(...)` or `@PreAuthorize`; that is where 403 starts to matter.
- **RS256 with key rotation**: private key signs, public keys (JWKS, `kid` header) verify; needed when other services verify tokens.
- **OAuth2 Resource Server**: Option B; the natural next step when moving to an external IdP.
- **Rate limiting the login endpoint**: BCrypt slows each guess but does not stop brute force; add a per-IP and per-account limit.

## Checklist for the AI using this skill

- [ ] Mode chosen; no files changed in Learn or Propose mode
- [ ] Project inspected: Java, Boot and Security versions, MVC (not WebFlux), identity source, password storage, error format, frontend
- [ ] Exact values stated (HS256, 60 min, 32+ byte secret, BCrypt 10, public routes); assumptions labeled
- [ ] Dependencies added; `JWT_SECRET` documented; startup fails on a bad secret
- [ ] Stateless chain, CSRF disabled, filter before `UsernamePasswordAuthenticationFilter`, not a `@Component`
- [ ] Passwords hashed; migration decision for existing users stated
- [ ] Every client-supplied identity replaced by `@AuthenticationPrincipal`; header name has zero hits
- [ ] 401 ProblemDetail + `WWW-Authenticate`; identical message for unknown user and wrong password
- [ ] H2 console (or other dev tools) disabled or restricted
- [ ] Frontend sends Bearer, logs out on 401, no longer sends `X-User-Id`
- [ ] Tests cover the checklist; real `./mvnw -q verify`, `npm run build` and curl results reported; no token or password in the report
- [ ] Limitations listed
